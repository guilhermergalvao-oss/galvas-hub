package com.galvas.hub.ui.face

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.RectF
import android.net.Uri
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.Store
import com.galvas.hub.ui.theme.OWNER
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Random
import kotlin.math.*

/** O que o rosto está fazendo. */
enum class FaceMode { IDLE, LISTENING, THINKING, SPEAKING }

/** Cores dos rabiscos (estilo das referências: verde-limão, vermelho, roxo, azul). */
val FaceAccents = listOf(Color(0xFFB6F23A), Color(0xFFE8231E), Color(0xFF9B2DBD), Color(0xFF2E5BFF))

// ===================== Montar a colagem a partir de uma foto =====================

data class FaceParts(
    val leftEye: RectF,
    val rightEye: RectF,
    val mouth: RectF,
    val face: RectF,
)

private fun decodeScaled(ctx: Context, uri: Uri): Bitmap? {
    val raw = if (android.os.Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val maxSide = max(info.size.width, info.size.height)
            if (maxSide > 1280) {
                val f = 1280f / maxSide
                dec.setTargetSize((info.size.width * f).toInt(), (info.size.height * f).toInt())
            }
        }
    } else {
        ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }?.let { b ->
            val f = min(1f, 1280f / max(b.width, b.height))
            Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
        }
    }
    return raw?.copy(Bitmap.Config.ARGB_8888, false)
}

object FaceStore {
    private fun img(ctx: Context) = File(ctx.filesDir, "rosto/recorte.png")
    private fun meta(ctx: Context) = File(ctx.filesDir, "rosto/partes.json")

    fun accent(ctx: Context) = FaceAccents[Store(ctx).getLong("faceAccent", 0).toInt().coerceIn(0, FaceAccents.lastIndex)]
    fun setAccent(ctx: Context, i: Int) = Store(ctx).putLong("faceAccent", i.toLong())
    fun version(ctx: Context) = Store(ctx).getLong("faceVersion", 0)

    fun load(ctx: Context): Pair<ImageBitmap, FaceParts>? = runCatching {
        if (!img(ctx).exists() || !meta(ctx).exists()) return null
        val bmp = android.graphics.BitmapFactory.decodeFile(img(ctx).path) ?: return null
        val j = JSONObject(meta(ctx).readText())
        fun r(k: String) = j.getJSONArray(k).let { RectF(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(), it.getDouble(2).toFloat(), it.getDouble(3).toFloat()) }
        bmp.asImageBitmap() to FaceParts(r("le"), r("re"), r("m"), r("f"))
    }.getOrNull()

    fun clear(ctx: Context) {
        img(ctx).delete(); meta(ctx).delete()
        Store(ctx).putLong("faceVersion", System.currentTimeMillis())
    }

    /**
     * Lê a foto, acha o rosto (ML Kit), recorta o fundo e guarda onde estão olhos e boca.
     * Tudo acontece no próprio celular. Devolve null se deu certo, ou a mensagem de erro.
     */
    suspend fun build(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val src = decodeScaled(ctx, uri) ?: return@withContext "Não consegui abrir essa foto."

            val input = InputImage.fromBitmap(src, 0)
            val detector = FaceDetection.getClient(
                FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                    .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                    .build(),
            )
            val faces = Tasks.await(detector.process(input))
            detector.close()
            val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                ?: return@withContext "Não achei um rosto nessa foto. Tente uma foto de frente, com o rosto bem visível."

            val segmenter = Segmentation.getClient(
                SelfieSegmenterOptions.Builder()
                    .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                    .enableRawSizeMask()
                    .build(),
            )
            val mask = runCatching { Tasks.await(segmenter.process(input)) }.getOrNull()
            segmenter.close()

            val fb = face.boundingBox
            val fw = fb.width().toFloat()
            val fh = fb.height().toFloat()
            // área do recorte: rosto + cabelo, sem os ombros
            val left = (fb.left - fw * 0.42f).toInt().coerceAtLeast(0)
            val right = (fb.right + fw * 0.42f).toInt().coerceAtMost(src.width)
            val top = (fb.top - fh * 0.75f).toInt().coerceAtLeast(0)
            val bottom = (fb.bottom + fh * 0.12f).toInt().coerceAtMost(src.height)
            val cw = right - left
            val ch = bottom - top
            if (cw < 40 || ch < 40) return@withContext "O rosto ficou pequeno demais na foto. Tente uma mais de perto."

            val px = IntArray(cw * ch)
            src.getPixels(px, 0, cw, left, top, cw, ch)
            val buf = mask?.buffer
            val mw = mask?.width ?: 0
            val chin = fb.bottom - top
            val cx = fb.exactCenterX() - left
            for (y in 0 until ch) {
                for (x in 0 until cw) {
                    var a = 1f
                    if (buf != null && mw > 0) {
                        val conf = buf.get((y + top) * mw + (x + left))
                        a = ((conf - 0.35f) / 0.3f).coerceIn(0f, 1f)
                    } else {
                        // sem recorte do fundo: oval suave
                        val dx = (x - cx) / (cw * 0.5f)
                        val dy = (y - ch * 0.5f) / (ch * 0.5f)
                        a = ((1f - (dx * dx + dy * dy)) * 4f).coerceIn(0f, 1f)
                    }
                    // some o pescoço/ombros abaixo do queixo
                    if (y > chin) a *= (1f - (y - chin) / (fh * 0.12f)).coerceIn(0f, 1f)
                    val p = px[y * cw + x]
                    px[y * cw + x] = (((p ushr 24) * a).toInt() shl 24) or (p and 0x00FFFFFF)
                }
            }
            val out = Bitmap.createBitmap(px, cw, ch, Bitmap.Config.ARGB_8888)

            fun lm(type: Int) = face.getLandmark(type)?.position
            val le = lm(FaceLandmark.LEFT_EYE)
            val re = lm(FaceLandmark.RIGHT_EYE)
            val ml = lm(FaceLandmark.MOUTH_LEFT)
            val mr = lm(FaceLandmark.MOUTH_RIGHT)
            val mb = lm(FaceLandmark.MOUTH_BOTTOM)
            val ew = fw * 0.27f
            val eh = fw * 0.17f
            fun eyeRect(p: android.graphics.PointF?, fallbackX: Float): RectF {
                val ex = (p?.x ?: (fb.left + fw * fallbackX)) - left
                val ey = (p?.y ?: (fb.top + fh * 0.4f)) - top
                return RectF(ex - ew / 2, ey - eh / 2, ex + ew / 2, ey + eh / 2)
            }
            // na foto, "LEFT_EYE" é o olho esquerdo da pessoa (fica à direita da imagem)
            val eyeA = eyeRect(le, 0.68f)
            val eyeB = eyeRect(re, 0.32f)
            val leftEye = if (eyeA.centerX() < eyeB.centerX()) eyeA else eyeB
            val rightEye = if (leftEye === eyeA) eyeB else eyeA
            val mouth = if (ml != null && mr != null) {
                val mTop = min(ml.y, mr.y) - fw * 0.09f
                val mBot = (mb?.y ?: (max(ml.y, mr.y) + fw * 0.08f)) + fw * 0.06f
                RectF(min(ml.x, mr.x) - fw * 0.08f - left, mTop - top, max(ml.x, mr.x) + fw * 0.08f - left, mBot - top)
            } else {
                RectF(fb.left + fw * 0.28f - left, fb.top + fh * 0.68f - top, fb.left + fw * 0.72f - left, fb.top + fh * 0.9f - top)
            }
            val faceR = RectF(fb.left - left.toFloat(), fb.top - top.toFloat(), fb.right - left.toFloat(), fb.bottom - top.toFloat())

            img(ctx).parentFile?.mkdirs()
            img(ctx).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
            fun a(r: RectF) = org.json.JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom)
            meta(ctx).writeText(JSONObject().put("le", a(leftEye)).put("re", a(rightEye)).put("m", a(mouth)).put("f", a(faceR)).toString())
            Store(ctx).putLong("faceVersion", System.currentTimeMillis())
            null
        } catch (e: Exception) {
            "Não consegui montar o rosto (${e.message ?: "erro"}). Tente outra foto."
        }
    }
}

// ===================== Desenho e animação =====================

/**
 * Rosto em colagem: foto recortada + pedaços de olhos/boca deslocados + rabiscos animados.
 * [level] = volume do microfone (ouvindo) ou "boca" (falando), de 0 a 1.
 * [wordTick] muda a cada palavra falada (a boca mexe).
 */
@Composable
fun CollageFace(
    modifier: Modifier,
    mode: FaceMode,
    level: Float = 0f,
    wordTick: Int = 0,
    accent: Color = FaceAccents[0],
    version: Long = 0,
    ctx: Context = androidx.compose.ui.platform.LocalContext.current,
) {
    val data = remember(version) { FaceStore.load(ctx) }
    val measurer = rememberTextMeasurer()

    // entrada: cai de cima e os rabiscos vão sendo desenhados
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    val drop = remember { Animatable(-1f) }
    LaunchedEffect(Unit) { drop.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 180f)) }

    // tempo contínuo + "tremidinha" de desenho à mão (muda a cada 110 ms)
    val inf = rememberInfiniteTransition(label = "face")
    val time by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "t")
    var boil by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(110); boil++ } }

    // boca: pulo a cada palavra
    val mouth = remember { Animatable(0f) }
    LaunchedEffect(wordTick) {
        if (mode == FaceMode.SPEAKING) { mouth.snapTo(1f); mouth.animateTo(0f, tween(260)) }
    }
    val lv by animateFloatAsState(level, tween(90), label = "lv")

    Canvas(modifier) {
        val dropY = drop.value * size.height * 0.6f
        translate(top = dropY) {
            if (data == null) drawPlaceholder(mode, lv, mouth.value, time, boil, accent, enter.value)
            else drawCollage(data.first, data.second, mode, lv, mouth.value, time, boil, accent, enter.value, measurer)
        }
    }
}

private fun jitter(seed: Int, amt: Float): (Float) -> Float {
    val r = Random(seed.toLong())
    return { v -> v + (r.nextFloat() - 0.5f) * 2 * amt }
}

/** Desenha um caminho "aparecendo" (efeito de traço sendo feito). */
private fun DrawScope.drawOn(path: Path, progress: Float, color: Color, width: Float, fill: Boolean = false) {
    if (progress <= 0f) return
    if (progress >= 1f) {
        if (fill) drawPath(path, color) else drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        return
    }
    val pm = PathMeasure()
    pm.setPath(path, false)
    val seg = Path()
    pm.getSegment(0f, pm.length * progress, seg, true)
    drawPath(seg, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun stage(enter: Float, from: Float, len: Float = 0.25f) = ((enter - from) / len).coerceIn(0f, 1f)

private fun DrawScope.drawCollage(
    img: ImageBitmap,
    parts: FaceParts,
    mode: FaceMode,
    level: Float,
    mouthPulse: Float,
    time: Float,
    boil: Int,
    accent: Color,
    enter: Float,
    measurer: androidx.compose.ui.text.TextMeasurer,
) {
    // encaixa a imagem no espaço (sem distorcer), deixando margem para os rabiscos
    val s = min(size.width * 0.78f / img.width, size.height * 0.86f / img.height)
    val dw = img.width * s
    val dh = img.height * s
    val ox = (size.width - dw) / 2
    val oy = (size.height - dh) / 2 + size.height * 0.04f
    fun map(r: RectF) = Rect(ox + r.left * s, oy + r.top * s, ox + r.right * s, oy + r.bottom * s)
    val faceR = map(parts.face)
    val unit = faceR.width

    // respiração suave
    val breathe = 1f + 0.012f * sin(time * 2)
    scale(breathe, Offset(size.width / 2, size.height / 2)) {
        // sombra recortada atrás (estilo da referência com sombra azul/colorida)
        drawImage(img, IntOffset.Zero, IntSize(img.width, img.height),
            IntOffset((ox + unit * 0.05f).toInt(), (oy + unit * 0.04f).toInt()), IntSize(dw.toInt(), dh.toInt()),
            colorFilter = ColorFilter.tint(accent.copy(alpha = 0.55f), BlendMode.SrcIn))
        // foto base
        drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(ox.toInt(), oy.toInt()), IntSize(dw.toInt(), dh.toInt()))

        val look = when (mode) {
            FaceMode.THINKING -> sin(time * 3) * unit * 0.035f
            else -> 0f
        }
        // ---- pedaço do olho esquerdo: formato arredondado, maior e deslocado ----
        val le = map(parts.leftEye)
        patch(img, parts.leftEye, s, ox, oy,
            Offset(-unit * 0.07f + look + sin(time) * unit * 0.006f, -unit * 0.035f), 1.32f, -7f + sin(time * 1.3f) * 1.2f,
            ovalPath(le.inflate(unit * 0.02f)), stage(enter, 0.15f))
        // ---- pedaço do olho direito: corte pontudo (estilo "estilhaço") ----
        val re = map(parts.rightEye)
        patch(img, parts.rightEye, s, ox, oy,
            Offset(unit * 0.06f + look, -unit * 0.05f + cos(time) * unit * 0.006f), 1.42f, 9f + cos(time * 1.1f) * 1.5f,
            shardPath(re.inflate(unit * 0.04f)), stage(enter, 0.25f))
        // ---- pedaço da boca: mexe quando fala ----
        val talk = if (mode == FaceMode.SPEAKING) (mouthPulse * 0.7f + (0.5f + 0.5f * sin(time * 40)) * 0.25f) else 0f
        val mr = map(parts.mouth)
        patch(img, parts.mouth, s, ox, oy,
            Offset(unit * 0.01f, unit * (0.03f + 0.05f * talk)), 1.22f + 0.1f * talk, -3f,
            roundedPath(mr.inflate(unit * 0.02f), unit * 0.12f), stage(enter, 0.35f), stretchY = 1f + 0.35f * talk)

        // ---------------- rabiscos ----------------
        val j = jitter(boil, unit * 0.006f)
        val ink = unit * 0.022f

        // coroa (em cima, puxando para a direita)
        val crownBob = sin(time * 2) * unit * 0.015f
        val cr = Rect(faceR.right - unit * 0.55f, faceR.top - unit * 0.78f + crownBob, faceR.right - unit * 0.05f, faceR.top - unit * 0.42f + crownBob)
        val crown = Path().apply {
            moveTo(j(cr.left), j(cr.bottom))
            lineTo(j(cr.left), j(cr.top + cr.height * 0.15f))
            lineTo(j(cr.left + cr.width * 0.25f), j(cr.top + cr.height * 0.6f))
            lineTo(j(cr.left + cr.width * 0.5f), j(cr.top))
            lineTo(j(cr.left + cr.width * 0.75f), j(cr.top + cr.height * 0.6f))
            lineTo(j(cr.right), j(cr.top + cr.height * 0.15f))
            lineTo(j(cr.right), j(cr.bottom))
            close()
            moveTo(j(cr.left - cr.width * 0.08f), j(cr.bottom + cr.height * 0.22f))
            lineTo(j(cr.right + cr.width * 0.05f), j(cr.bottom + cr.height * 0.15f))
        }
        rotate(-12f, cr.center) { drawOn(crown, stage(enter, 0.5f), accent, ink) }

        // risquinhos de "impacto" na têmpora esquerda (3 triângulos abertos)
        val flash = if (mode == FaceMode.LISTENING) 0.5f + 0.5f * level else 0f
        for (k in 0..2) {
            val ang = Math.toRadians((200.0 + k * 28))
            val base = Offset(faceR.left - unit * 0.04f, faceR.top + unit * 0.12f)
            val r1 = unit * (0.12f + 0.03f * flash)
            val r2 = unit * (0.36f + 0.06f * flash)
            val w = 0.12
            val p = Path().apply {
                moveTo(j(base.x + (cos(ang - w) * r1).toFloat()), j(base.y + (sin(ang - w) * r1).toFloat()))
                lineTo(j(base.x + (cos(ang - w * 1.6) * r2).toFloat()), j(base.y + (sin(ang - w * 1.6) * r2).toFloat()))
                lineTo(j(base.x + (cos(ang + w * 1.6) * r2).toFloat()), j(base.y + (sin(ang + w * 1.6) * r2).toFloat()))
                lineTo(j(base.x + (cos(ang + w) * r1).toFloat()), j(base.y + (sin(ang + w) * r1).toFloat()))
                close()
            }
            drawOn(p, stage(enter, 0.55f + k * 0.05f, 0.15f), accent, ink)
        }

        // círculo rabiscado em volta do olho direito (cresce com a sua voz)
        val ring = re.translate(Offset(unit * 0.06f, -unit * 0.05f))
        val grow = 1f + 0.25f * level
        for (k in 0..2) {
            val rr = Random((boil / 2 + k * 31).toLong())
            val w = ring.width * (0.85f + rr.nextFloat() * 0.15f) * grow
            val h = ring.height * (1.25f + rr.nextFloat() * 0.2f) * grow
            val c = Offset(ring.center.x + (rr.nextFloat() - 0.5f) * unit * 0.03f, ring.center.y + (rr.nextFloat() - 0.5f) * unit * 0.03f)
            val path = Path().apply { addOval(Rect(c.x - w, c.y - h, c.x + w, c.y + h)) }
            rotate(-15f + k * 9f + (if (mode == FaceMode.LISTENING) sin(time * 6) * 4f else 0f), c) {
                drawOn(path, stage(enter, 0.62f + k * 0.04f, 0.2f), accent, ink * 0.75f)
            }
        }

        // três tracinhos em cima da cabeça
        for (k in 0..2) {
            val x = faceR.center.x + unit * (0.02f + k * 0.11f)
            val y = faceR.top - unit * 0.12f - (if (k == 1) unit * 0.04f else 0f)
            val p = Path().apply { moveTo(j(x), j(y)); lineTo(j(x + unit * 0.02f), j(y - unit * 0.07f)) }
            drawOn(p, stage(enter, 0.7f + k * 0.03f, 0.1f), accent, ink * 1.2f)
        }

        // pontinhos brancos na bochecha (piscam quando pensa)
        val blink = if (mode == FaceMode.THINKING) ((time * 6).toInt() % 3) else -1
        for (k in 0..2) {
            if (k == blink) continue
            val c = Offset(le.left + unit * (0.02f + k * 0.07f), le.bottom + unit * 0.18f)
            if (stage(enter, 0.75f + k * 0.03f, 0.1f) > 0f) {
                drawOval(Color.White, Offset(c.x - unit * 0.018f, c.y - unit * 0.032f), Size(unit * 0.036f, unit * 0.064f))
            }
        }

        // "assinatura" no queixo
        if (enter > 0.85f) {
            val t = measurer.measure(
                OWNER, TextStyle(color = Color.White, fontSize = (unit / 7f / density).sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold),
            )
            rotate(-10f, Offset(mr.left, mr.bottom)) {
                drawText(t, topLeft = Offset(mr.left - unit * 0.05f, mr.bottom + unit * 0.01f), alpha = stage(enter, 0.85f, 0.15f))
            }
        }
    }
}

/** Recorta um pedaço da foto, aumenta, gira e cola por cima com borda branca e sombra. */
private fun DrawScope.patch(
    img: ImageBitmap,
    src: RectF,
    s: Float,
    ox: Float,
    oy: Float,
    shift: Offset,
    zoom: Float,
    angle: Float,
    shape: Path,
    appear: Float,
    stretchY: Float = 1f,
) {
    if (appear <= 0f) return
    val bounds = shape.getBounds()
    val center = bounds.center + shift
    val k = (0.6f + 0.4f * appear)
    rotate(angle * appear, center) {
        translate(shift.x, shift.y) {
            scale(zoom * k, zoom * k * stretchY, bounds.center) {
                // sombra
                translate(6f, 9f) { drawPath(shape, Color.Black.copy(alpha = 0.35f * appear)) }
                clipPath(shape) {
                    // um pouco maior que o buraco, para cobrir bem
                    val pad = 0.15f
                    val srcL = (src.left - src.width() * pad).coerceAtLeast(0f)
                    val srcT = (src.top - src.height() * pad).coerceAtLeast(0f)
                    val srcR = (src.right + src.width() * pad).coerceAtMost(img.width.toFloat())
                    val srcB = (src.bottom + src.height() * pad).coerceAtMost(img.height.toFloat())
                    drawImage(
                        img,
                        IntOffset(srcL.toInt(), srcT.toInt()), IntSize((srcR - srcL).toInt().coerceAtLeast(1), (srcB - srcT).toInt().coerceAtLeast(1)),
                        IntOffset((ox + srcL * s).toInt(), (oy + srcT * s).toInt()), IntSize(((srcR - srcL) * s).toInt().coerceAtLeast(1), ((srcB - srcT) * s).toInt().coerceAtLeast(1)),
                        alpha = appear,
                    )
                }
                drawPath(shape, Color.White.copy(alpha = 0.9f * appear), style = Stroke(3.5f))
            }
        }
    }
}

private fun ovalPath(r: Rect) = Path().apply { addOval(r) }
private fun roundedPath(r: Rect, rad: Float) = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(r, androidx.compose.ui.geometry.CornerRadius(rad))) }
private fun shardPath(r: Rect) = Path().apply {
    moveTo(r.left, r.top + r.height * 0.35f)
    lineTo(r.left + r.width * 0.45f, r.top)
    lineTo(r.right, r.top + r.height * 0.1f)
    lineTo(r.right - r.width * 0.05f, r.bottom - r.height * 0.15f)
    lineTo(r.left + r.width * 0.55f, r.bottom)
    lineTo(r.left + r.width * 0.15f, r.bottom - r.height * 0.1f)
    close()
}

/** Rosto rabiscado original (enquanto você não escolhe uma foto). */
private fun DrawScope.drawPlaceholder(mode: FaceMode, level: Float, mouthPulse: Float, time: Float, boil: Int, accent: Color, enter: Float) {
    val u = min(size.width, size.height)
    val c = Offset(size.width / 2, size.height / 2 + u * 0.03f)
    val j = jitter(boil, u * 0.004f)
    val ink = u * 0.018f
    val breathe = 1f + 0.015f * sin(time * 2)
    scale(breathe, c) {
        // cabeça: recorte colorido com sombra
        val head = Path().apply { addOval(Rect(c.x - u * 0.26f, c.y - u * 0.33f, c.x + u * 0.26f, c.y + u * 0.33f)) }
        translate(u * 0.03f, u * 0.025f) { drawPath(head, accent.copy(alpha = 0.6f)) }
        drawPath(head, Color(0xFF8B5A3C))
        // cabelo (cachinhos rabiscados)
        for (k in 0..13) {
            val a = Math.toRadians(200.0 + k * 10.5)
            val p = Offset(c.x + (cos(a) * u * 0.26f).toFloat(), c.y - u * 0.05f + (sin(a) * u * 0.32f).toFloat())
            drawCircle(Color(0xFF1B1210), u * 0.055f, Offset(j(p.x), j(p.y)))
        }
        // olhos (pedaços colados)
        val look = if (mode == FaceMode.THINKING) sin(time * 3) * u * 0.02f else 0f
        for (side in listOf(-1, 1)) {
            val e = Offset(c.x + side * u * 0.1f + look, c.y - u * 0.03f)
            rotate(side * 8f, e) {
                drawOval(Color.White, Offset(e.x - u * 0.07f, e.y - u * 0.035f), Size(u * 0.14f, u * 0.07f))
                drawOval(Color.Black, Offset(e.x - u * 0.07f, e.y - u * 0.035f), Size(u * 0.14f, u * 0.07f), style = Stroke(ink))
                drawCircle(Color.Black, u * 0.018f, Offset(e.x + look * 0.5f, e.y))
            }
        }
        // boca (trapézio rosa, mexe quando fala)
        val talk = if (mode == FaceMode.SPEAKING) mouthPulse * 0.8f + 0.2f * (0.5f + 0.5f * sin(time * 40)) else 0f
        val mo = Path().apply {
            moveTo(j(c.x - u * 0.12f), j(c.y + u * 0.12f))
            lineTo(j(c.x + u * 0.14f), j(c.y + u * 0.12f))
            lineTo(j(c.x + u * 0.1f), j(c.y + u * (0.19f + 0.06f * talk)))
            lineTo(j(c.x - u * 0.1f), j(c.y + u * (0.19f + 0.06f * talk)))
            close()
        }
        drawPath(mo, Color(0xFFE88A8A))
        drawPath(mo, Color.Black, style = Stroke(ink, join = StrokeJoin.Round))
        // coroa
        val cr = Rect(c.x + u * 0.02f, c.y - u * 0.52f + sin(time * 2) * u * 0.01f, c.x + u * 0.26f, c.y - u * 0.38f)
        val crown = Path().apply {
            moveTo(j(cr.left), j(cr.bottom)); lineTo(j(cr.left), j(cr.top + cr.height * 0.2f))
            lineTo(j(cr.left + cr.width * 0.33f), j(cr.top + cr.height * 0.65f)); lineTo(j(cr.center.x), j(cr.top))
            lineTo(j(cr.right - cr.width * 0.33f), j(cr.top + cr.height * 0.65f)); lineTo(j(cr.right), j(cr.top + cr.height * 0.2f))
            lineTo(j(cr.right), j(cr.bottom)); close()
        }
        rotate(-12f, cr.center) { drawOn(crown, stage(enter, 0.4f), accent, ink) }
        // círculo rabiscado (reage à voz)
        val g = 1f + 0.3f * level
        rotate(-15f, Offset(c.x + u * 0.1f, c.y - u * 0.03f)) {
            drawOn(Path().apply { addOval(Rect(c.x + u * (0.1f - 0.12f * g), c.y - u * 0.1f * g, c.x + u * (0.1f + 0.12f * g), c.y + u * 0.07f * g)) },
                stage(enter, 0.5f), accent, ink * 0.8f)
        }
        // impacto
        for (k in 0..2) {
            val a = Math.toRadians(195.0 + k * 25)
            val p = Path().apply {
                moveTo(j(c.x + (cos(a) * u * 0.3f).toFloat()), j(c.y - u * 0.12f + (sin(a) * u * 0.3f).toFloat()))
                lineTo(j(c.x + (cos(a) * u * 0.42f).toFloat()), j(c.y - u * 0.12f + (sin(a) * u * 0.42f).toFloat()))
            }
            drawOn(p, stage(enter, 0.6f + k * 0.05f, 0.15f), accent, ink * 1.3f)
        }
    }
}
