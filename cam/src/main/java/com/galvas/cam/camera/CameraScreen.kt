package com.galvas.cam.camera

import android.view.HapticFeedbackConstants
import androidx.camera.core.ImageCapture
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.galvas.cam.core.Advice
import com.galvas.cam.core.Tip
import com.galvas.cam.media.Jobs
import com.galvas.cam.media.Library
import com.galvas.cam.refs.Refs
import com.galvas.cam.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CameraScreen(volumeKey: SharedFlow<Unit>, openGallery: () -> Unit, openCreate: () -> Unit, openRefs: () -> Unit = {}, swapInto: (java.io.File, android.net.Uri) -> Unit = { _, _ -> }) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val hap = LocalView.current
    val scope = rememberCoroutineScope()
    val engine = remember { Engine(ctx) }
    val preview = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }

    var guide by rememberSaveable { mutableStateOf(true) }
    var turbo by rememberSaveable { mutableStateOf(true) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var timer by rememberSaveable { mutableIntStateOf(0) }
    var countdown by remember { mutableIntStateOf(0) }
    var blink by remember { mutableStateOf(false) }
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    var sun by remember { mutableFloatStateOf(0f) }
    var touched by remember { mutableLongStateOf(0L) }

    LaunchedEffect(engine.front, engine.videoMode, engine.tall) { focusAt = null; engine.bind(owner, preview) }
    LaunchedEffect(guide) { engine.guideOn = guide }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { engine.startSensors() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { engine.stopSensors() }
    DisposableEffect(Unit) { onDispose { engine.release() } }
    LaunchedEffect(touched) { if (touched > 0) { delay(4000); focusAt = null } }
    LaunchedEffect(blink) { if (blink) { delay(90); blink = false } }

    // copiando uma pose, o que manda é a referência: o guia sai da frente
    val ghost = Refs.ghost.takeIf { !engine.videoMode }
    var see by rememberSaveable { mutableFloatStateOf(0.4f) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    val advice = engine.advice.takeIf { guide && ghost == null }
    val ready = advice?.tip == Tip.READY
    LaunchedEffect(ready) { if (ready) hap.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }

    fun shoot() {
        if (countdown > 0) { countdown = -1; return }
        if (engine.recording) { engine.toggleRecording {}; return }
        scope.launch {
            if (timer > 0) {
                countdown = timer
                while (countdown > 0) { delay(1000); if (countdown < 0) { countdown = 0; return@launch }; countdown-- }
            }
            hap.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (engine.videoMode) engine.toggleRecording { uri ->
                // a fila (Jobs) é do app inteiro: o vídeo continua sendo melhorado mesmo saindo desta tela
                scope.launch { Library.refresh(ctx) }
                if (turbo) Jobs.video(ctx, uri)
            } else {
                val ref = ghost
                engine.takePhoto { f -> blink = true; Jobs.photo(ctx, f, turbo) { if (ref != null) Refs.taken = ref to it } }
            }
        }
    }
    val shootNow by rememberUpdatedState(::shoot)
    LaunchedEffect(Unit) { volumeKey.collect { shootNow() } }

    Column(Modifier.fillMaxSize().background(Cam.Bg).statusBarsPadding().navigationBarsPadding()) {
        // ---- ajustes ----
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            if (engine.recording) {
                Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Cam.Red)); Spacer(Modifier.width(8.dp))
                    val s = engine.recordingMs / 1000
                    Text("%d:%02d".format(s / 60, s % 60), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                val clear = Color.Transparent
                RoundButton(
                    when (engine.flash) { ImageCapture.FLASH_MODE_ON -> CamIcons.FlashOn; ImageCapture.FLASH_MODE_AUTO -> CamIcons.FlashAuto; else -> CamIcons.FlashOff },
                    when (engine.flash) { ImageCapture.FLASH_MODE_ON -> "Flash ligado"; ImageCapture.FLASH_MODE_AUTO -> "Flash automático"; else -> "Flash desligado" },
                    engine::nextFlash, bg = clear, enabled = engine.hasFlash, on = engine.flash == ImageCapture.FLASH_MODE_ON && engine.hasFlash,
                )
                Box {
                    RoundButton(CamIcons.Timer, if (timer == 0) "Timer desligado" else "Timer de $timer segundos", { timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 } }, bg = clear, on = timer > 0)
                    if (timer > 0) Text("$timer", color = Cam.Sun, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(Cam.Bg).padding(horizontal = 4.dp))
                }
                RoundButton(CamIcons.Grid, "Linhas de composição", { grid = !grid }, bg = clear, on = grid)
                Box(
                    Modifier.size(56.dp, 48.dp).clip(RoundedCornerShape(24.dp)).clickable(enabled = !engine.videoMode, role = Role.Button) { engine.tall = !engine.tall }
                        .semantics { contentDescription = "Formato da foto" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (engine.tall || engine.videoMode) "9:16" else "3:4", fontWeight = FontWeight.SemiBold, color = if (engine.videoMode) Cam.Muted else Cam.Text)
                }
                Pill("Criar", openCreate, icon = CamIcons.Create, modifier = Modifier.height(48.dp))
            }
        }

        // ---- imagem da câmera ----
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val r = if (engine.tall || engine.videoMode) 9f / 16f else 3f / 4f
            val w = minOf(maxWidth, maxHeight * r)
            Box(Modifier.size(w, w / r).clip(RoundedCornerShape(18.dp)).clipToBounds()) {
                AndroidView({ preview }, Modifier.fillMaxSize())
                if (ghost != null) AsyncImage(ghost, "Referência apagada para copiar a pose", Modifier.fillMaxSize().graphicsLayer { alpha = see; scaleX = if (flipped) -1f else 1f }, contentScale = ContentScale.Crop)
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            var moved = 0f; var pinched = false
                            val start = sun
                            do {
                                val e = awaitPointerEvent()
                                if (e.changes.count { it.pressed } > 1) {
                                    pinched = true
                                    val z = e.calculateZoom()
                                    if (z != 1f) engine.zoomTo(engine.zoom * z)
                                    e.changes.forEach { it.consume() }
                                } else if (!pinched) {
                                    val c = e.changes.first(); moved += c.positionChange().y
                                    // depois de tocar para focar, arrastar muda a luz
                                    if (focusAt != null && abs(moved) > 12.dp.toPx()) {
                                        sun = (start - moved / size.height * 2.5f).coerceIn(-1f, 1f); engine.expose(sun); touched = System.nanoTime()
                                    }
                                }
                            } while (e.changes.any { it.pressed })
                            if (!pinched && abs(moved) < 12.dp.toPx()) { focusAt = down.position; sun = 0f; engine.focus(preview, down.position.x, down.position.y); touched = System.nanoTime() }
                        }
                    },
                ) {
                    if (grid) grid()
                    focusAt?.let { focusFrame(it, sun) }
                    if (advice != null) guide(advice, engine.roll)
                    if (blink) drawRect(Color.Black)
                }
                if (advice != null && countdown <= 0) GuideCard(advice, Modifier.align(Alignment.TopCenter)) { engine.zoomTo(it) }
                if (countdown > 0) Text("$countdown", fontSize = 120.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.Center))
                Zooms(engine, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
                if (ghost != null && countdown <= 0) GhostBar(see, { see = it }, flipped, { flipped = !flipped }, { Refs.ghost = null }, Modifier.align(Alignment.TopCenter))
                Refs.taken?.let { (f, u) ->
                    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 76.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Pill("Me colocar na referência", { Refs.taken = null; Refs.ghost = null; swapInto(f, u) }, icon = CamIcons.Swap, filled = true)
                        RoundButton(CamIcons.Close, "Dispensar", { Refs.taken = null })
                    }
                }
                engine.error?.let {
                    Column(Modifier.align(Alignment.Center).padding(24.dp).clip(RoundedCornerShape(20.dp)).background(Cam.Panel).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(it); Spacer(Modifier.height(12.dp))
                        Pill("Tentar de novo", { scope.launch { engine.bind(owner, preview) } }, filled = true)
                    }
                }
            }
        }

        // ---- guia e turbo ----
        AnimatedVisibility(!engine.recording, enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                Toggle("Guia", CamIcons.Guide, guide) { guide = !guide }
                Toggle("Turbo", CamIcons.Turbo, turbo) { turbo = !turbo }
                Row(Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(if (ghost != null) Cam.Sun else Cam.Panel).clickable(role = Role.Button, onClick = openRefs).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    val c = if (ghost != null) Color.Black else Cam.Text
                    Icon(CamIcons.Pose, null, tint = c, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Pose", color = c, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        val busy = when { Jobs.video -> "Melhorando vídeo: ${(Jobs.videoProgress * 100).toInt()}%"; Jobs.photos > 0 && turbo -> "Melhorando foto"; else -> "" }
        Text(busy, color = Cam.Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp).height(18.dp))

        // ---- foto / vídeo ----
        Row(Modifier.align(Alignment.CenterHorizontally)) {
            listOf(false to "Foto", true to "Vídeo").forEach { (v, name) ->
                val sel = engine.videoMode == v
                Box(
                    Modifier.height(44.dp).widthIn(min = 76.dp).clip(RoundedCornerShape(22.dp)).clickable(enabled = !engine.recording, role = Role.Tab) { engine.flash = ImageCapture.FLASH_MODE_OFF; engine.videoMode = v },
                    contentAlignment = Alignment.Center,
                ) { Text(name, fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Normal, color = if (sel) Cam.Sun else Cam.Muted) }
            }
        }

        // ---- disparo ----
        Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 16.dp, top = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            val last = Library.items.firstOrNull()
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Cam.Panel).border(1.5.dp, Cam.Line, RoundedCornerShape(16.dp))
                    .clickable(enabled = !engine.recording, role = Role.Button, onClickLabel = "Abrir galeria", onClick = openGallery),
                contentAlignment = Alignment.Center,
            ) {
                if (last == null) Icon(CamIcons.Gallery, "Galeria", tint = Cam.Muted)
                else AsyncImage(last.uri, "Galeria", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Shutter(engine.videoMode, engine.recording, ready, engine.busy, ::shoot)
            RoundButton(CamIcons.Flip, "Trocar câmera", { engine.front = !engine.front }, size = 56.dp, bg = Cam.Panel, enabled = !engine.recording)
        }
    }
}

/** Controles da referência apagada: quanto ela aparece, espelhar e tirar. */
@Composable
private fun GhostBar(see: Float, change: (Float) -> Unit, flipped: Boolean, flip: () -> Unit, close: () -> Unit, modifier: Modifier) {
    Row(modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Cam.Glass).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Imite a pose", fontWeight = FontWeight.SemiBold, fontSize = 13.sp); Spacer(Modifier.width(10.dp))
        Slider(see, change, Modifier.weight(1f).semantics { contentDescription = "Quanto a referência aparece" }, valueRange = 0.1f..0.85f, colors = SliderDefaults.colors(thumbColor = Cam.Sun, activeTrackColor = Cam.Sun, inactiveTrackColor = Cam.Line))
        RoundButton(CamIcons.Mirror, "Espelhar referência", flip, on = flipped, bg = Color.Transparent, size = 44.dp)
        RoundButton(CamIcons.Close, "Tirar referência", close, bg = Color.Transparent, size = 44.dp)
    }
}

@Composable
private fun Toggle(name: String, icon: ImageVector, on: Boolean, click: () -> Unit) {
    val bg by animateColorAsState(if (on) Cam.Text else Cam.Panel, label = "t")
    val fg = if (on) Color.Black else Cam.Muted
    Row(
        Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(bg).clickable(role = Role.Switch, onClick = click)
            .semantics { contentDescription = "$name ${if (on) "ligado" else "desligado"}" }.padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
        Text(name, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Shutter(video: Boolean, rec: Boolean, ready: Boolean, busy: Boolean, click: () -> Unit) {
    val ring by animateColorAsState(if (ready) Cam.Good else Color.White, label = "ring")
    val k by animateFloatAsState(if (rec) 0.42f else if (busy) 0.68f else 0.8f, tween(160), label = "k")
    val round by animateFloatAsState(if (rec) 0.25f else 0.5f, tween(160), label = "round")
    Box(
        Modifier.size(80.dp).clip(CircleShape).clickable(role = Role.Button, onClick = click)
            .semantics { contentDescription = if (rec) "Parar gravação" else if (video) "Gravar vídeo" else "Tirar foto" },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(ring, size.minDimension / 2 - 2.dp.toPx(), style = Stroke(4.dp.toPx()))
            val s = size.minDimension * k
            drawRoundRect(if (video) Cam.Red else Color.White, Offset((size.width - s) / 2, (size.height - s) / 2), Size(s, s), CornerRadius(s * round))
        }
    }
}

@Composable
private fun Zooms(e: Engine, modifier: Modifier) {
    val stops = listOf(e.minZoom, 1f, 2f, 3f).filter { it in e.minZoom..e.maxZoom }.distinctBy { (it * 10).roundToInt() }
    if (stops.size < 2) return
    val sel = stops.minBy { abs(it - e.zoom) }
    Row(modifier.clip(RoundedCornerShape(24.dp)).background(Cam.Glass)) {
        stops.forEach { z ->
            val on = z == sel
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { e.zoomTo(z) }, contentAlignment = Alignment.Center) {
                Text(if (on) fmt(e.zoom) + "×" else fmt(z), color = if (on) Cam.Sun else Cam.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun fmt(z: Float) = if (abs(z - z.roundToInt()) < 0.05f) "${z.roundToInt()}" else "%.1f".format(z).replace('.', ',')

@Composable
fun GuideCard(a: Advice, modifier: Modifier = Modifier, onZoom: (Float) -> Unit) {
    val ready = a.tip == Tip.READY
    val bg by animateColorAsState(if (ready) Cam.Good else Cam.Glass, label = "g")
    val fg = if (ready) Color.Black else Cam.Text
    Row(
        modifier.padding(12.dp).clip(RoundedCornerShape(26.dp)).background(bg).heightIn(min = 52.dp)
            .then(if (a.zoom != null) Modifier.clickable(role = Role.Button) { onZoom(a.zoom) } else Modifier)
            .padding(start = 8.dp, end = 18.dp, top = 6.dp, bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            val p by animateFloatAsState(a.score / 100f, tween(300), label = "p")
            Canvas(Modifier.fillMaxSize()) {
                val st = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round); val i = 3.dp.toPx(); val s = Size(size.width - 2 * i, size.height - 2 * i)
                drawArc(fg.copy(alpha = 0.22f), 0f, 360f, false, Offset(i, i), s, style = st)
                drawArc(if (ready) Color.Black else Cam.Sun, -90f, 360f * p, false, Offset(i, i), s, style = st)
            }
            Text("${a.score}", color = fg, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(10.dp))
        Text(a.text + (a.zoom?.let { " (toque: ${fmt(it)}×)" } ?: ""), color = fg, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp)
    }
}

private fun DrawScope.grid() {
    val c = Color.White.copy(alpha = 0.35f)
    for (i in 1..2) {
        drawLine(c, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1.dp.toPx())
        drawLine(c, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.dp.toPx())
    }
}

/** Quadrado amarelo com o solzinho: arrastar para cima clareia, para baixo escurece. */
private fun DrawScope.focusFrame(at: Offset, sun: Float) {
    val s = 76.dp.toPx(); val w = 1.5.dp.toPx(); val y = Cam.Sun
    drawRect(y, Offset(at.x - s / 2, at.y - s / 2), Size(s, s), style = Stroke(w))
    val side = if (at.x + s / 2 + 30.dp.toPx() > size.width) -1 else 1
    val x = at.x + side * (s / 2 + 18.dp.toPx()); val cy = at.y - sun * s * 0.75f
    val r = 5.dp.toPx(); val gap = 14.dp.toPx()
    drawLine(y, Offset(x, at.y - s), Offset(x, maxOf(at.y - s, cy - gap)), w)
    drawLine(y, Offset(x, minOf(at.y + s, cy + gap)), Offset(x, at.y + s), w)
    drawCircle(y, r, Offset(x, cy))
    for (i in 0 until 8) { val a = i * 0.785398f; drawLine(y, Offset(x + cos(a) * r * 1.6f, cy + sin(a) * r * 1.6f), Offset(x + cos(a) * r * 2.2f, cy + sin(a) * r * 2.2f), w) }
}

/** Desenho do guia: cantos em volta do assunto, o alvo onde ele deve ficar e a linha de nível. */
private fun DrawScope.guide(a: Advice, roll: Float) {
    val good = a.tip == Tip.READY
    val color = if (good) Cam.Good else Cam.Sun
    val w = 2.5.dp.toPx()
    a.subject?.let { s ->
        val sw = s.w * size.width; val sh = s.h * size.height
        val l = s.cx * size.width - sw / 2; val t = s.cy * size.height - sh / 2
        val k = minOf(sw, sh) * 0.22f
        for ((px, py) in listOf(l to t, l + sw to t, l to t + sh, l + sw to t + sh)) {
            val dx = if (px == l) k else -k; val dy = if (py == t) k else -k
            drawLine(color, Offset(px, py), Offset(px + dx, py), w, StrokeCap.Round)
            drawLine(color, Offset(px, py), Offset(px, py + dy), w, StrokeCap.Round)
        }
        if (a.tip == Tip.MOVE) {
            val from = Offset(s.cx * size.width, s.cy * size.height); val to = Offset(a.targetX * size.width, a.targetY * size.height)
            drawCircle(color, 6.dp.toPx(), from)
            drawCircle(Color.White, 20.dp.toPx(), to, style = Stroke(w))
            val d = to - from; val len = d.getDistance()
            if (len > 34.dp.toPx()) drawLine(color, from, from + d * ((len - 20.dp.toPx()) / len), w, StrokeCap.Round)
        }
    }
    if (a.tip == Tip.LEVEL) {
        val c = Offset(size.width / 2, size.height / 2); val r = size.width * 0.2f; val t = Math.toRadians(-roll.toDouble())
        val d = Offset((cos(t) * r).toFloat(), (sin(t) * r).toFloat())
        drawLine(Color.White.copy(alpha = 0.5f), c - Offset(r * 1.5f, 0f), c - Offset(r * 1.1f, 0f), w)
        drawLine(Color.White.copy(alpha = 0.5f), c + Offset(r * 1.1f, 0f), c + Offset(r * 1.5f, 0f), w)
        drawLine(Cam.Sun, c - d, c + d, w * 1.4f, StrokeCap.Round)
    }
}
