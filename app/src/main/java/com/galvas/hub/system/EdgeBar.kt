package com.galvas.hub.system

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.galvas.hub.data.Store
import com.galvas.hub.ui.components.Ring
import com.galvas.hub.ui.theme.Hub
import java.time.LocalDate

/** Formato da barra: sai da borda direita com curvas côncavas em cima e embaixo. */
class SideTabShape(private val flare: Dp = 20.dp, private val radius: Dp = 30.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val f = with(density) { flare.toPx() }
        val r = with(density) { radius.toPx() }
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w, 0f)
            quadraticTo(w, f, w - f, f)
            lineTo(r, f)
            quadraticTo(0f, f, 0f, f + r)
            lineTo(0f, h - f - r)
            quadraticTo(0f, h - f, r, h - f)
            lineTo(w - f, h - f)
            quadraticTo(w, h - f, w, h)
            close()
        }
        return Outline.Generic(p)
    }
}

/** Dono de ciclo de vida mínimo para o Compose funcionar dentro de uma janela de serviço. */
internal class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun stop() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}

/** Janela que avisa quando você toca fora dela (para recolher a barra). */
@SuppressLint("ViewConstructor")
private class OutsideAwareFrame(ctx: Context, val onOutside: () -> Unit) : FrameLayout(ctx) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_OUTSIDE) { onOutside(); return true }
        return super.dispatchTouchEvent(ev)
    }
}

/**
 * Barra lateral que fica por cima de qualquer app (mesmo com o Galvas Hub fechado).
 * Recolhida é só uma alcinha na borda direita; toque ou puxe para abrir.
 */
class EdgeBar(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var root: OutsideAwareFrame? = null
    private var owner: OverlayOwner? = null
    private val expanded = mutableStateOf(false)

    val isShowing get() = root != null

    fun show() {
        if (root != null || wm == null) return
        val o = OverlayOwner().also { it.start() }
        val frame = OutsideAwareFrame(ctx) { expanded.value = false }
        val compose = ComposeView(ctx).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent { EdgeContent(ctx, expanded) }
        }
        frame.setViewTreeLifecycleOwner(o)
        frame.setViewTreeSavedStateRegistryOwner(o)
        frame.addView(compose)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            y = -(ctx.resources.displayMetrics.heightPixels * 0.12f).toInt() // um pouco acima do meio
        }
        try {
            wm.addView(frame, lp)
            root = frame
            owner = o
        } catch (e: Exception) {
            o.stop()
        }
    }

    fun hide() {
        root?.let { runCatching { wm?.removeView(it) } }
        owner?.stop()
        root = null
        owner = null
    }
}

private data class EdgeData(val battery: Int, val tasksPct: Float, val tasksLeft: Int, val habitsPct: Float, val habitsLabel: String)

private fun readEdgeData(ctx: Context): EdgeData {
    val s = Store(ctx)
    val today = LocalDate.now().toEpochDay()
    val tasks = s.loadTasks()
    val habits = s.loadHabits()
    val done = habits.count { it.doneOn(today) }
    return EdgeData(
        battery = readBattery(ctx).level,
        tasksPct = if (tasks.isEmpty()) 0f else tasks.count { it.done } / tasks.size.toFloat(),
        tasksLeft = tasks.count { !it.done },
        habitsPct = if (habits.isEmpty()) 0f else done / habits.size.toFloat(),
        habitsLabel = if (habits.isEmpty()) "—" else "$done/${habits.size}",
    )
}

// ===================== Apps da roda =====================

data class WheelApp(val pkg: String, val label: String, val icon: ImageBitmap?)

object Wheel {
    // Usados até você escolher os seus (só aparecem os que estão instalados)
    private val DEFAULTS = listOf(
        "com.whatsapp", "com.instagram.android", "com.spotify.music", "com.google.android.youtube",
        "com.pinterest", "com.sec.android.app.camera", "com.android.chrome", "com.sec.android.gallery3d",
        "com.google.android.apps.maps",
    )

    fun pkgs(s: Store): List<String> {
        val raw = s.getString("wheelApps", "")
        if (raw.isBlank()) return DEFAULTS
        val a = org.json.JSONArray(raw)
        return (0 until a.length()).map { a.getString(it) }
    }

    fun save(s: Store, list: List<String>) = s.putString("wheelApps", org.json.JSONArray(list).toString())

    fun load(ctx: Context): List<WheelApp> {
        val pm = ctx.packageManager
        return pkgs(Store(ctx)).mapNotNull { pkg ->
            if (pm.getLaunchIntentForPackage(pkg) == null) return@mapNotNull null
            runCatching {
                val info = pm.getApplicationInfo(pkg, 0)
                WheelApp(
                    pkg, pm.getApplicationLabel(info).toString(),
                    runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull(),
                )
            }.getOrNull()
        }
    }

    fun launch(ctx: Context, pkg: String) {
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
            ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

// ===================== Conteúdo da barra =====================

@Composable
private fun EdgeContent(ctx: Context, expanded: MutableState<Boolean>) {
    val store = remember { Store(ctx) }
    var data by remember { mutableStateOf(readEdgeData(ctx)) }
    var apps by remember { mutableStateOf<List<WheelApp>>(emptyList()) }
    var mode by remember { mutableStateOf(store.getLong("edgeMode", 1).toInt()) } // 0 painel, 1 roda
    var opacity by remember { mutableStateOf(store.getLong("edgeAlpha", 60) / 100f) }

    LaunchedEffect(expanded.value) {
        if (expanded.value) {
            data = readEdgeData(ctx)
            apps = Wheel.load(ctx).let { l -> if (Focus.isActive(ctx)) l.filterNot { Focus.isSocial(it.pkg) } else l }
            opacity = store.getLong("edgeAlpha", 60) / 100f
        }
    }
    val bg = Color.Black.copy(alpha = opacity.coerceIn(0.2f, 1f))

    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            visible = expanded.value,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
        ) {
            Column(horizontalAlignment = Alignment.End) {
                // seletor: roda de apps / painel
                Row(
                    Modifier.padding(end = 12.dp, bottom = 6.dp).clip(CircleShape).background(bg).padding(4.dp),
                ) {
                    listOf(Icons.Rounded.Apps to 1, Icons.Rounded.MusicNote to 3, Icons.Rounded.Tune to 2, Icons.Rounded.DonutLarge to 0).forEach { (icon, m) ->
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .background(if (mode == m) Color.White else Color.Transparent)
                                .clickable { mode = m; store.putLong("edgeMode", m.toLong()) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(icon, null, tint = if (mode == m) Color.Black else Color.White, modifier = Modifier.size(18.dp)) }
                    }
                }
                when (mode) {
                    1 -> AppWheel(apps, bg) { pkg -> expanded.value = false; Wheel.launch(ctx, pkg) }
                    2 -> ModesPanel(ctx, bg, expanded)
                    3 -> MusicArc(ctx, bg)
                    else -> InfoPanel(ctx, data, bg, expanded)
                }
            }
        }
        if (!expanded.value) {
            // alcinha recolhida (translúcida)
            Box(
                Modifier
                    .width(22.dp)
                    .height(84.dp)
                    .clickable { expanded.value = true }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, drag -> if (drag < -8) expanded.value = true }
                    },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    Modifier.padding(end = 3.dp).width(5.dp).height(64.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = (opacity * 0.6f).coerceIn(0.15f, 0.6f))),
                )
            }
        }
    }
}

@Composable
private fun InfoPanel(ctx: Context, data: EdgeData, bg: Color, expanded: MutableState<Boolean>) {
    Column(
        Modifier
            .width(86.dp)
            .clip(SideTabShape())
            .background(bg)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { _, drag -> if (drag > 12) expanded.value = false }
            }
            .padding(start = 10.dp, end = 22.dp, top = 34.dp, bottom = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        EdgeRing(Icons.Rounded.BatteryChargingFull, data.battery / 100f, Hub.Orange, "${data.battery}%")
        EdgeRing(Icons.Rounded.Checklist, data.tasksPct, Hub.Green, "${data.tasksLeft} rest.")
        EdgeRing(Icons.Rounded.LocalFireDepartment, data.habitsPct, Hub.Yellow, data.habitsLabel)
        Box(Modifier.width(30.dp).height(1.dp).background(Color(0x33FFFFFF)))
        EdgeButton(Icons.Rounded.Mic, Color.White, Color.Black) {
            expanded.value = false
            ctx.startActivity(Launch.listen(ctx))
        }
        EdgeButton(Icons.Rounded.PlayArrow, Hub.Green, Color.Black) { MediaHub.togglePlay(ctx) }
        // Tédio: chama um bichinho do labirinto
        EdgeButton(Icons.Rounded.SportsEsports, Hub.Purple, Color.White) { expanded.value = false; Pets.spawn(ctx) }
        // analisar a tela com a IA / só tirar print
        EdgeButton(Icons.Rounded.Visibility, Hub.Purple, Color.White) {
            expanded.value = false
            ScreenTools.analyze(null, 250)
        }
        EdgeButton(Icons.Rounded.Screenshot, Color(0xFF2A2A2C), Color.White) {
            expanded.value = false
            ScreenTools.print(250)
        }
        EdgeButton(Icons.Rounded.Settings, Color(0xFF2A2A2C), Color.White) {
            expanded.value = false
            ctx.startActivity(Launch.tab(ctx, 0))
        }
    }
}

/**
 * Roda de apps: meia roda saindo da borda direita.
 * Arraste para cima/baixo para girar; o app da frente (apontando para a esquerda) fica em destaque.
 * Toque num ícone ou no nome do app da frente para abrir.
 */
@Composable
private fun AppWheel(apps: List<WheelApp>, bg: Color, onLaunch: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val wDp = 200.dp
    val hDp = 340.dp
    val ringR = 128.dp
    val iconDp = 46.dp

    if (apps.isEmpty()) {
        Box(
            Modifier.size(170.dp, 120.dp).clip(SideTabShape()).background(bg).padding(18.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Escolha os apps da roda no Galvas Hub", color = Color.White, fontSize = 12.sp) }
        return
    }

    val n = apps.size
    val step = 360f / maxOf(n, 9) // no máximo 40° entre os apps
    var rot by remember { mutableFloatStateOf(0f) }
    val shown by animateFloatAsState(rot, spring(dampingRatio = 0.8f, stiffness = 400f), label = "wheel")
    // índice do app na frente
    val sel = (((-Math.round(rot / step)) % n) + n) % n
    var lastSel by remember { mutableIntStateOf(sel) }
    LaunchedEffect(sel) {
        if (sel != lastSel) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); lastSel = sel }
    }

    Box(
        Modifier
            .size(wDp, hDp)
            .clipToBounds()
            .pointerInput(n) {
                detectVerticalDragGestures(
                    onDragEnd = { rot = Math.round(rot / step) * step },
                ) { change, dy ->
                    change.consume()
                    rot -= dy * 0.32f
                }
            },
    ) {
        // meia roda de fundo
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width, size.height / 2)
            val rBg = size.height / 2 - 4f
            drawCircle(bg, rBg, c)
            drawCircle(Color.White.copy(alpha = 0.10f), rBg, c, style = Stroke(1.5f))
            drawCircle(Color.White.copy(alpha = 0.06f), with(density) { ringR.toPx() }, c, style = Stroke(with(density) { 56.dp.toPx() }))
            // marcador da posição de seleção
            drawCircle(Color.White.copy(alpha = 0.18f), with(density) { (iconDp / 2 + 7.dp).toPx() },
                Offset(c.x - with(density) { ringR.toPx() }, c.y))
        }

        val cxPx = with(density) { wDp.toPx() }
        val cyPx = with(density) { hDp.toPx() } / 2
        val rPx = with(density) { ringR.toPx() }
        val half = with(density) { iconDp.toPx() } / 2

        apps.forEachIndexed { i, app ->
            // ângulo relativo à frente (0 = apontando para a esquerda)
            var d = (i * step + shown) % 360f
            if (d > 180f) d -= 360f
            if (d < -180f) d += 360f
            if (kotlin.math.abs(d) > 100f) return@forEachIndexed
            val theta = Math.toRadians((180f + d).toDouble())
            val x = cxPx + rPx * kotlin.math.cos(theta).toFloat()
            val y = cyPx + rPx * kotlin.math.sin(theta).toFloat()
            val front = i == sel
            Box(
                Modifier
                    .offset { IntOffset((x - half).toInt(), (y - half).toInt()) }
                    .size(iconDp)
                    .graphicsLayer {
                        val sc = if (front) 1.18f else 0.86f
                        scaleX = sc; scaleY = sc
                        alpha = (1f - kotlin.math.abs(d) / 110f).coerceIn(0.15f, 1f)
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onLaunch(app.pkg) },
                contentAlignment = Alignment.Center,
            ) {
                if (app.icon != null) Image(app.icon, app.label, Modifier.fillMaxSize())
                else Icon(Icons.Rounded.Apps, app.label, tint = Color.White)
            }
        }

        // nome do app da frente
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .width(78.dp)
                .padding(end = 10.dp)
                .clickable { onLaunch(apps[sel].pkg) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(apps[sel].label, color = Color.White, fontSize = 13.sp, maxLines = 2, textAlign = TextAlign.Center)
            Text("abrir", color = Color.White.copy(alpha = 0.55f), fontSize = 10.sp)
        }
    }
}

/**
 * Roda de músicas (referência "People / Works"): as capas ficam num arco grande saindo da borda.
 * Gire para cima/baixo; a capa da frente fica grande com o nome. Toque nela para tocar.
 * Mostra a fila do player (Spotify) ou, sem fila, as músicas que você mais ouviu.
 */
@Composable
private fun MusicArc(ctx: Context, bg: Color) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var items by remember { mutableStateOf<List<MusicItem>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Music.version.intValue) {
        items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Music.wheelItems(ctx) }
        loaded = true
    }
    val wDp = 236.dp
    val hDp = 420.dp
    val ringR = 168.dp
    val coverDp = 50.dp

    if (items.isEmpty()) {
        Box(Modifier.size(190.dp, 130.dp).clip(SideTabShape()).background(bg).padding(18.dp), contentAlignment = Alignment.Center) {
            Text(
                if (!loaded) "Carregando…" else if (!MediaHub.hasAccess(ctx)) "Ligue o acesso a notificações do Galvas Hub para ver suas músicas"
                else "Toque umas músicas no Spotify que elas aparecem aqui",
                color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center,
            )
        }
        return
    }

    val n = items.size
    val step = 360f / maxOf(n, 14)
    var rot by remember { mutableFloatStateOf(0f) }
    val shown by animateFloatAsState(rot, spring(dampingRatio = 0.8f, stiffness = 380f), label = "music")
    val sel = (((-Math.round(rot / step)) % n) + n) % n
    var lastSel by remember { mutableIntStateOf(sel) }
    LaunchedEffect(sel) { if (sel != lastSel) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); lastSel = sel } }
    val front = items[sel]

    Column(horizontalAlignment = Alignment.End) {
        Box(
            Modifier.size(wDp, hDp).clipToBounds().pointerInput(n) {
                detectVerticalDragGestures(onDragEnd = { rot = Math.round(rot / step) * step }) { change, dy ->
                    change.consume(); rot -= dy * 0.26f
                }
            },
        ) {
            val cx = with(density) { wDp.toPx() }
            val cy = with(density) { hDp.toPx() } / 2
            val rPx = with(density) { ringR.toPx() }
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width, size.height / 2)
                drawCircle(bg, size.height / 2 - 2f, c)
                // trilho fino do arco, como na referência
                drawCircle(Color.White.copy(alpha = 0.12f), rPx, c, style = Stroke(1.2f))
                drawCircle(Color.White.copy(alpha = 0.06f), rPx * 0.62f, c, style = Stroke(1f))
                // traços ligando cada capa ao centro (estilo "raios")
                items.indices.forEach { i ->
                    var d = (i * step + shown) % 360f
                    if (d > 180f) d -= 360f; if (d < -180f) d += 360f
                    if (kotlin.math.abs(d) > 95f) return@forEach
                    val th = Math.toRadians((180f + d).toDouble())
                    val p1 = Offset(c.x + rPx * 0.68f * kotlin.math.cos(th).toFloat(), c.y + rPx * 0.68f * kotlin.math.sin(th).toFloat())
                    val p2 = Offset(c.x + rPx * 0.84f * kotlin.math.cos(th).toFloat(), c.y + rPx * 0.84f * kotlin.math.sin(th).toFloat())
                    drawLine(Color.White.copy(alpha = if (i == sel) 0.7f else 0.18f), p1, p2, 1.5f)
                }
            }
            items.forEachIndexed { i, it ->
                var d = (i * step + shown) % 360f
                if (d > 180f) d -= 360f; if (d < -180f) d += 360f
                if (kotlin.math.abs(d) > 95f) return@forEachIndexed
                val th = Math.toRadians((180f + d).toDouble())
                val x = cx + rPx * kotlin.math.cos(th).toFloat()
                val y = cy + rPx * kotlin.math.sin(th).toFloat()
                val isFront = i == sel
                val half = with(density) { coverDp.toPx() } / 2
                Box(
                    Modifier.offset { IntOffset((x - half).toInt(), (y - half).toInt()) }.size(coverDp)
                        .graphicsLayer {
                            val sc = if (isFront) 1.45f else 0.9f
                            scaleX = sc; scaleY = sc
                            alpha = (1f - kotlin.math.abs(d) / 100f).coerceIn(0.12f, 1f)
                        }
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF2A2A2C))
                        .then(if (isFront) Modifier.border(1.5.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier)
                        .clickable { if (isFront) Music.play(ctx, it) else rot = -i * step },
                    contentAlignment = Alignment.Center,
                ) {
                    if (it.art != null) Image(it.art, it.title, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Icon(Icons.Rounded.MusicNote, null, tint = Color.White)
                }
            }
            // nome da música da frente, dentro do arco
            Column(
                Modifier.align(Alignment.CenterEnd).width(96.dp).padding(end = 12.dp).clickable { Music.play(ctx, front) },
                horizontalAlignment = Alignment.End,
            ) {
                Text(front.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, textAlign = TextAlign.End)
                Text(front.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, maxLines = 2, textAlign = TextAlign.End)
                Spacer(Modifier.height(4.dp))
                Text("▶ tocar", color = Hub.Green, fontSize = 10.sp)
            }
        }
        // controles
        Row(
            Modifier.padding(end = 14.dp, top = 4.dp).clip(CircleShape).background(bg).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(Icons.Rounded.SkipPrevious to { MediaHub.previous(ctx) }, Icons.Rounded.PlayArrow to { MediaHub.togglePlay(ctx) },
                Icons.Rounded.SkipNext to { MediaHub.next(ctx) }).forEach { (ic, act) ->
                Box(Modifier.size(34.dp).clip(CircleShape).clickable { act() }, contentAlignment = Alignment.Center) {
                    Icon(ic, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** Modos rápidos (estilo das referências): volume em pílula + Som/Vibrar/Silencioso/Foco. */
@Composable
private fun ModesPanel(ctx: Context, bg: Color, expanded: MutableState<Boolean>) {
    val am = remember { ctx.getSystemService(android.media.AudioManager::class.java) }
    val max = remember { am?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15 }
    var vol by remember { mutableIntStateOf(am?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0) }
    var mode by remember { mutableIntStateOf(Modes.current(ctx)) }
    var needAccess by remember { mutableStateOf(false) }

    fun setVol(y: Float, h: Float) {
        val f = (1f - y / h).coerceIn(0f, 1f)
        vol = Math.round(f * max)
        runCatching { am?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, vol, 0) }
    }

    Row(
        Modifier
            .clip(SideTabShape())
            .background(bg)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { _, drag -> if (drag > 12) expanded.value = false }
            }
            .padding(start = 12.dp, end = 24.dp, top = 30.dp, bottom = 30.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // volume de mídia: pílula branca que enche de baixo para cima
        Box(
            Modifier
                .size(width = 54.dp, height = 210.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF3A3A3C))
                .pointerInput(max) {
                    detectTapGestures { setVol(it.y, size.height.toFloat()) }
                }
                .pointerInput(max) {
                    detectVerticalDragGestures { ch, _ -> ch.consume(); setVol(ch.position.y, size.height.toFloat()) }
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(vol / max.toFloat()).background(Color.White))
            Icon(
                Icons.Rounded.VolumeUp, null, tint = Color(0xFF3A3A3C),
                modifier = Modifier.padding(bottom = 12.dp).size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple(Modes.NORMAL, Icons.Rounded.NotificationsActive, Color.White),
                Triple(Modes.VIBRATE, Icons.Rounded.Vibration, Hub.Blue),
                Triple(Modes.SILENT, Icons.Rounded.NotificationsOff, Hub.Pink),
                Triple(Modes.FOCUS, Icons.Rounded.DarkMode, Hub.Purple),
            ).forEach { (m, icon, color) ->
                val on = mode == m
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(if (on) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable {
                            if (Modes.set(ctx, m)) { mode = Modes.current(ctx); needAccess = false }
                            else needAccess = true
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(Modes.names[m] ?: "", color = Color.White, fontSize = 13.sp, fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else null)
                }
            }
            if (needAccess) {
                Text(
                    "Permitir\n\"Não perturbe\"", color = Hub.Yellow, fontSize = 11.sp,
                    modifier = Modifier.clickable { expanded.value = false; Modes.openAccess(ctx) }.padding(4.dp),
                )
            }
        }
    }
}

@Composable
private fun EdgeRing(icon: ImageVector, p: Float, c: Color, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Ring(p, c, 44.dp, 4.dp) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.height(4.dp))
        Text(label, color = Color.White, fontSize = 11.sp)
    }
}

@Composable
private fun EdgeButton(icon: ImageVector, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp)) }
}
