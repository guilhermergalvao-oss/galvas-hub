package com.galvas.cam.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PointF
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.FaceDetector
import android.net.Uri
import android.provider.MediaStore
import android.util.Rational
import android.view.Surface
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.galvas.cam.core.*
import com.galvas.cam.media.Library
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/** Cuida da câmera de verdade: prévia, foto, vídeo, zoom, foco e a análise para o guia. */
class Engine(private val ctx: Context) : SensorEventListener {
    var front by mutableStateOf(false)
    var videoMode by mutableStateOf(false)
    var tall by mutableStateOf(false) // false = 3:4, true = 9:16
    var flash by mutableStateOf(ImageCapture.FLASH_MODE_OFF)
    var zoom by mutableFloatStateOf(1f); private set
    var minZoom by mutableFloatStateOf(1f); private set
    var maxZoom by mutableFloatStateOf(1f); private set
    var hasFlash by mutableStateOf(false); private set
    var advice by mutableStateOf<Advice?>(null); private set
    var roll by mutableFloatStateOf(0f); private set
    var recordingMs by mutableLongStateOf(-1L); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)

    val recording get() = recordingMs >= 0
    @Volatile var guideOn = true

    private var camera: Camera? = null
    private var capture: ImageCapture? = null
    private var video: VideoCapture<Recorder>? = null
    private var rec: Recording? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val main = ContextCompat.getMainExecutor(ctx)
    private val sensors = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val grav = FloatArray(3)
    @Volatile private var pose = Pose()
    private var steady = Steady()
    private var lastRun = 0L

    fun startSensors() {
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }
    fun stopSensors() = sensors.unregisterListener(this)
    fun release() { rec?.stop(); stopSensors(); worker.shutdown() }

    suspend fun bind(owner: LifecycleOwner, view: PreviewView) {
        try {
            val provider = ProcessCameraProvider.awaitInstance(ctx)
            fun lensFor(f: Boolean) = if (f) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            if (!provider.hasCamera(lensFor(front))) {
                // só troca de lado se o outro lado existir (mudar "front" já chama esta função de novo)
                if (provider.hasCamera(lensFor(!front))) { front = !front; return }
                error = "Este celular não liberou nenhuma câmera para o app."
                return
            }
            val lens = lensFor(front)
            steady = Steady(); advice = null; pose = pose.copy(turn = 0)
            val wide = tall || videoMode
            val ratio = if (wide) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            val res = ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build()
            val preview = Preview.Builder().setResolutionSelector(res).build().also { it.surfaceProvider = view.surfaceProvider }
            val analysis = ImageAnalysis.Builder().setResolutionSelector(
                ResolutionSelector.Builder().setAspectRatioStrategy(ratio)
                    .setResolutionStrategy(ResolutionStrategy(android.util.Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build(),
            ).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build().also { it.setAnalyzer(worker, ::analyze) }

            val port = ViewPort.Builder(if (wide) Rational(9, 16) else Rational(3, 4), Surface.ROTATION_0).build()
            fun group(vararg u: UseCase) = UseCaseGroup.Builder().setViewPort(port).apply { u.forEach { addUseCase(it) } }.build()

            provider.unbindAll()
            capture = null; video = null
            camera = if (videoMode) {
                val v = VideoCapture.Builder(
                    Recorder.Builder().setQualitySelector(
                        QualitySelector.fromOrderedList(listOf(Quality.FHD, Quality.HD, Quality.SD), FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)),
                    ).build(),
                ).setVideoStabilizationEnabled(stabilizes(provider, lens)).build()
                video = v
                try { provider.bindToLifecycle(owner, lens, group(preview, v, analysis)) } catch (e: IllegalArgumentException) {
                    // celular simples pode não aguentar guia + gravação juntos: fica sem o guia, mas grava
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, lens, group(preview, v))
                }
            } else {
                val c = ImageCapture.Builder().setResolutionSelector(res).setJpegQuality(97)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setFlashMode(flash).build()
                capture = c
                provider.bindToLifecycle(owner, lens, group(preview, c, analysis))
            }
            hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
            camera?.cameraInfo?.zoomState?.removeObservers(owner)
            camera?.cameraInfo?.zoomState?.observe(owner) { z -> zoom = z.zoomRatio; minZoom = z.minZoomRatio; maxZoom = z.maxZoomRatio }
            if (videoMode && hasFlash) camera?.cameraControl?.enableTorch(flash == ImageCapture.FLASH_MODE_ON)
            error = null
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            error = "Não consegui abrir a câmera. Feche outros apps que usam a câmera e tente de novo."
        }
    }

    private fun stabilizes(p: ProcessCameraProvider, lens: CameraSelector) =
        runCatching { Recorder.getVideoCapabilities(p.getCameraInfo(lens)).isStabilizationSupported }.getOrDefault(false)

    fun nextFlash() {
        flash = if (videoMode) (if (flash == ImageCapture.FLASH_MODE_ON) ImageCapture.FLASH_MODE_OFF else ImageCapture.FLASH_MODE_ON) else when (flash) {
            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        capture?.flashMode = flash
        if (videoMode) camera?.cameraControl?.enableTorch(flash == ImageCapture.FLASH_MODE_ON)
    }

    fun zoomTo(z: Float) { camera?.cameraControl?.setZoomRatio(z.coerceIn(minZoom, maxZoom)) }

    fun focus(view: PreviewView, x: Float, y: Float) {
        val p = view.meteringPointFactory.createPoint(x, y)
        camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(p).setAutoCancelDuration(5, TimeUnit.SECONDS).build())
        expose(0f)
    }

    /** -1 = mais escuro, 1 = mais claro. */
    fun expose(v: Float) {
        val s = camera?.cameraInfo?.exposureState ?: return
        if (!s.isExposureCompensationSupported) return
        val r = s.exposureCompensationRange
        camera?.cameraControl?.setExposureCompensationIndex((if (v >= 0) v * r.upper else -v * r.lower).toInt().coerceIn(r.lower, r.upper))
    }

    fun takePhoto(onReady: (File) -> Unit) {
        val c = capture ?: return
        if (busy) return
        busy = true
        val f = File(ctx.cacheDir, "foto_${System.nanoTime()}.jpg")
        val meta = ImageCapture.Metadata().apply { isReversedHorizontal = front } // selfie sai como você se viu na tela
        c.takePicture(ImageCapture.OutputFileOptions.Builder(f).setMetadata(meta).build(), main, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) { busy = false; onReady(f) }
            override fun onError(e: ImageCaptureException) { busy = false; f.delete(); error = "A foto falhou. Tente de novo." }
        })
    }

    @SuppressLint("MissingPermission")
    fun toggleRecording(onReady: (Uri) -> Unit) {
        rec?.let { it.stop(); rec = null; return }
        val v = video ?: return
        val out = MediaStoreOutputOptions.Builder(ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "VID_${Library.stamp()}.mp4")
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Library.videoPath)
            },
        ).build()
        val mic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        recordingMs = 0
        rec = v.output.prepareRecording(ctx, out).apply { if (mic) withAudioEnabled() }.start(main) { e ->
            when (e) {
                is VideoRecordEvent.Status -> if (recording) recordingMs = e.recordingStats.recordedDurationNanos / 1_000_000
                is VideoRecordEvent.Finalize -> {
                    recordingMs = -1; rec = null
                    val uri = e.outputResults.outputUri
                    // sair do app no meio encerra a gravação, mas o que já foi gravado vale
                    if (uri != Uri.EMPTY && (!e.hasError() || e.recordingStats.numBytesRecorded > 0 && e.error != VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA)) onReady(uri)
                    else error = "O vídeo não foi salvo. Tente de novo."
                }
                else -> Unit
            }
        }
    }

    // ---------------- Análise para o guia ----------------

    private fun analyze(img: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (!guideOn || now - lastRun < 160) return // ~6 vezes por segundo: suave e sem esquentar o celular
            lastRun = now
            val f = small(img)
            val a = Guide.advise(f.first, face(f.second, f.third), pose, ZoomInfo(zoom, minZoom, maxZoom), front)
            val shown = steady.next(a, now)
            main.execute { advice = if (guideOn) shown else null }
        } catch (_: Exception) {
        } finally { img.close() }
    }

    /** Reduz o quadro da câmera, já em pé (e espelhado na câmera da frente, igual à prévia). */
    private fun small(img: ImageProxy): Triple<Frame, IntArray, Int> {
        val crop = img.cropRect; val rot = img.imageInfo.rotationDegrees
        val swap = rot % 180 != 0
        val uw = if (swap) crop.height() else crop.width(); val uh = if (swap) crop.width() else crop.height()
        val w = 48; val h = (48f * uh / uw).toInt().coerceIn(24, 96)
        val k = 5; val bw = w * k; val bh = h * k
        val big = IntArray(bw * bh)
        val y = FloatArray(w * h); val u = FloatArray(w * h); val v = FloatArray(w * h)
        val (py, pu, pv) = img.planes
        val by = py.buffer; val bu = pu.buffer; val bv = pv.buffer
        for (j in 0 until bh) for (i in 0 until bw) {
            val a = ((i + 0.5f) / bw).let { if (front) 1f - it else it }; val b = (j + 0.5f) / bh
            val sx: Float; val sy: Float
            when (rot) { 90 -> { sx = b; sy = 1 - a } 180 -> { sx = 1 - a; sy = 1 - b } 270 -> { sx = 1 - b; sy = a } else -> { sx = a; sy = b } }
            val x = crop.left + min(crop.width() - 1, (sx * crop.width()).toInt()); val yy = crop.top + min(crop.height() - 1, (sy * crop.height()).toInt())
            val l = by.get(yy * py.rowStride + x * py.pixelStride).toInt() and 255
            big[j * bw + i] = (255 shl 24) or (l shl 16) or (l shl 8) or l
            y[j / k * w + i / k] += l / 255f / (k * k)
            if (i % k == 2 && j % k == 2) {
                u[j / k * w + i / k] = ((bu.get(yy / 2 * pu.rowStride + x / 2 * pu.pixelStride).toInt() and 255) - 128) / 255f
                v[j / k * w + i / k] = ((bv.get(yy / 2 * pv.rowStride + x / 2 * pv.pixelStride).toInt() and 255) - 128) / 255f
            }
        }
        return Triple(Frame(w, h, y, u, v), big, bw)
    }

    /** Detector de rosto que já vem no Android há anos: simples, rápido, sem internet e sem baixar nada. */
    private fun face(px: IntArray, w: Int): Subject? {
        val h = px.size / w
        val bmp = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.RGB_565, false)
        val found = arrayOfNulls<FaceDetector.Face>(3)
        val n = FaceDetector(w, h, 3).findFaces(bmp, found)
        bmp.recycle()
        val best = (0 until n).mapNotNull { found[it] }.filter { it.confidence() > 0.5f }.maxByOrNull { it.eyesDistance() } ?: return null
        val mid = PointF().also { best.getMidPoint(it) }
        val e = best.eyesDistance()
        return Subject(mid.x / w, mid.y / h, e * 2.3f / w, e * 3.1f / h, 1f, true)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val raw = FloatArray(3) { e.values[it] }
        val jolt = sqrt((0..2).sumOf { ((raw[it] - grav[it]) * (raw[it] - grav[it])).toDouble() }).toFloat()
        for (i in 0..2) grav[i] += (raw[i] - grav[i]) * 0.2f
        val (x, y, z) = grav
        // celular em pé: y = 9.8. Girado no sentido do relógio, x fica negativo.
        val r = Math.toDegrees(atan2(-x, y).toDouble()).toFloat()
        val p = Math.toDegrees(atan2(z, hypot(x, y)).toDouble()).toFloat()
        // deitado (foto na horizontal) também vale: mede em relação ao lado mais próximo
        val near = when { r > 45 && r < 135 -> r - 90; r < -45 && r > -135 -> r + 90; abs(r) >= 135 -> 0f; else -> r }
        val facing = if (front) -p else p
        // foto deitada sai deitada: avisa a câmera para que lado o celular está virado
        val turn = if (abs(p) > 65f) pose.turn else if (r in 60f..120f) 1 else if (r in -120f..-60f) -1 else if (abs(r) < 30f) 0 else pose.turn
        if (turn != pose.turn && !recording) {
            val rot = when (turn) { 1 -> Surface.ROTATION_270; -1 -> Surface.ROTATION_90; else -> Surface.ROTATION_0 }
            capture?.targetRotation = rot; video?.targetRotation = rot
        }
        pose = Pose(near, facing, pose.shake + (jolt - pose.shake) * 0.15f, turn)
        if (abs(near - roll) > 0.2f) roll = near
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
}
