package com.galvas.hub.ui.components

import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono

// ===================== Fundo granulado com brilho =====================

private fun noiseBitmap(size: Int): ImageBitmap {
    val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val r = java.util.Random(7)
    val px = IntArray(size * size) {
        val v = r.nextInt(256)
        android.graphics.Color.argb(255, v, v, v)
    }
    bmp.setPixels(px, 0, size, 0, 0, size, size)
    return bmp.asImageBitmap()
}

@Composable
fun HubBackground(accent: Color, content: @Composable BoxScope.() -> Unit) {
    val noise = remember { noiseBitmap(220) }
    val grain = remember(noise) { ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated)) }
    val a by animateColorAsState(accent, tween(900), label = "accent")
    Box(
        Modifier
            .fillMaxSize()
            .background(Hub.Bg)
            .drawBehind {
                val c1 = Offset(size.width * 0.1f, size.height * 0.05f)
                drawCircle(
                    Brush.radialGradient(listOf(a.copy(alpha = 0.32f), Color.Transparent), c1, size.width * 0.95f),
                    radius = size.width * 0.95f, center = c1,
                )
                val c2 = Offset(size.width * 1.05f, size.height * 0.7f)
                drawCircle(
                    Brush.radialGradient(listOf(Hub.Purple.copy(alpha = 0.14f), Color.Transparent), c2, size.width * 0.8f),
                    radius = size.width * 0.8f, center = c2,
                )
                drawRect(grain, alpha = 0.045f)
            },
        content = content,
    )
}

// ===================== Card de vidro escuro =====================

private val CardBrush = Brush.verticalGradient(listOf(Hub.CardTop, Hub.Card))
private val CardEdge = Brush.verticalGradient(listOf(Color(0x2EFFFFFF), Color(0x08FFFFFF)))

/** O card "afunda" um pouquinho quando você toca. */
fun Modifier.pressScale(source: MutableInteractionSource): Modifier = composed {
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.97f else 1f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}

/** Entrada suave: os cards sobem e aparecem um depois do outro. */
fun Modifier.riseIn(index: Int, play: Boolean): Modifier = if (!play) this else composed {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(380, delayMillis = index * 55, easing = FastOutSlowInEasing)) }
    graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 28.dp.toPx() }
}

/** Cabeçalho das telas abertas pela aba "Mais". */
@Composable
fun SubHeader(small: String, big: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
        Spacer(Modifier.width(14.dp))
        Column {
            Label(small)
            Text(big, color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 30.dp,
    glow: Color? = null,
    padding: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = remember(radius) { RoundedCornerShape(radius) }
    val touch = remember { MutableInteractionSource() }
    Column(
        modifier
            .then(if (onClick != null) Modifier.pressScale(touch) else Modifier)
            .then(
                // o brilho é preparado uma vez só, não a cada quadro (rolagem mais leve)
                if (glow != null) Modifier.drawWithCache {
                    val c = Offset(size.width * 0.25f, size.height * 0.9f)
                    val r = size.maxDimension * 0.85f
                    val brush = Brush.radialGradient(listOf(glow.copy(alpha = 0.30f), Color.Transparent), c, r)
                    onDrawBehind { drawCircle(brush, r, c) }
                } else Modifier
            )
            .clip(shape)
            .background(CardBrush)
            .border(1.dp, CardEdge, shape)
            .then(if (onClick != null) Modifier.clickable(touch, LocalIndication.current, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

// ===================== Anel de progresso =====================

@Composable
fun Ring(
    progress: Float,
    color: Color,
    diameter: Dp,
    stroke: Dp = 5.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(900), label = "ring")
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val tl = Offset(s / 2, s / 2)
            val arc = Size(size.width - s, size.height - s)
            drawArc(Hub.Track, 0f, 360f, false, tl, arc, style = Stroke(s))
            if (p > 0f) drawArc(color, -90f, 360f * p, false, tl, arc, style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

// ===================== Formato de pasta (aba no topo) =====================

class FolderShape(
    private val radius: Dp = 28.dp,
    private val tabFraction: Float = 0.45f,
    private val tabHeight: Dp = 20.dp,
    private val mirror: Boolean = false, // aba do lado direito
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }
        val th = with(density) { tabHeight.toPx() }
        val w = size.width
        val tw = w * tabFraction
        fun x(v: Float) = if (mirror) w - v else v
        val p = Path().apply {
            moveTo(x(0f), r)
            quadraticTo(x(0f), 0f, x(r), 0f)
            lineTo(x(tw - th * 1.2f), 0f)
            cubicTo(x(tw - th * 0.3f), 0f, x(tw - th * 0.5f), th, x(tw + th * 0.5f), th)
            lineTo(x(w - r), th)
            quadraticTo(x(w), th, x(w), th + r)
            lineTo(x(w), size.height - r)
            quadraticTo(x(w), size.height, x(w - r), size.height)
            lineTo(x(r), size.height)
            quadraticTo(x(0f), size.height, x(0f), size.height - r)
            close()
        }
        return Outline.Generic(p)
    }
}

/**
 * Pasta no estilo das referências: fundo colorido (ou foto) com aba de um lado,
 * frente de vidro fosco com aba do outro, nome, legenda em mono e botão quadrado.
 */
@Composable
fun GlassFolder(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    light: Boolean = false,
    selected: Boolean = false,
    buttonIcon: ImageVector? = null,
    onButton: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    back: @Composable BoxScope.() -> Unit,
) {
    val backShape = FolderShape(radius = 22.dp, tabFraction = 0.42f, tabHeight = 14.dp, mirror = true)
    val frontShape = FolderShape(radius = 22.dp, tabFraction = 0.5f, tabHeight = 14.dp)
    Box(modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        // fundo (aparece por cima da frente)
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.78f).clip(backShape).background(Color(0xFF26262A)), content = back)
        // frente de vidro
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.66f)
                .clip(frontShape)
                .background(
                    if (light) Brush.verticalGradient(listOf(Color(0xD9F4F4F6), Color(0xF2DCDCE0)))
                    else Brush.verticalGradient(listOf(Color(0x99202022), Color(0xF20D0D0E))),
                )
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) (if (light) Color.Black else Color.White) else Color(0x40FFFFFF),
                    frontShape,
                )
                .padding(start = 14.dp, end = 10.dp, top = 24.dp, bottom = 10.dp),
        ) {
            Column(Modifier.align(Alignment.TopStart).padding(end = 44.dp)) {
                Text(
                    title, color = if (light) Color.Black else Color.White, fontSize = 15.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(subtitle, color = if (light) Color(0xFF55555A) else Hub.Muted, fontFamily = Mono, fontSize = 11.sp, maxLines = 1)
            }
            if (buttonIcon != null) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(36.dp).clip(RoundedCornerShape(11.dp))
                        .background(if (light) Color(0xFFE4E4E8) else Color.Black)
                        .border(1.dp, if (light) Color(0x33000000) else Color(0x33FFFFFF), RoundedCornerShape(11.dp))
                        .then(if (onButton != null) Modifier.clickable(onClick = onButton) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { Icon(buttonIcon, null, tint = if (light) Color.Black else Color.White, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}

// ===================== Barra que "nasce" da borda da tela =====================

class EdgeTabShape(private val flare: Dp = 22.dp, private val radius: Dp = 30.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val f = with(density) { flare.toPx() }
        val r = with(density) { radius.toPx() }
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(0f, h)
            quadraticTo(f, h, f, h - f)
            lineTo(f, r)
            quadraticTo(f, 0f, f + r, 0f)
            lineTo(w - f - r, 0f)
            quadraticTo(w - f, 0f, w - f, r)
            lineTo(w - f, h - f)
            quadraticTo(w - f, h, w, h)
            close()
        }
        return Outline.Generic(p)
    }
}

@Composable
fun EdgeNav(
    items: List<Pair<ImageVector, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // barra compacta: a bolinha branca desliza até a aba escolhida
    val item = 42.dp
    val gap = 6.dp
    val x by androidx.compose.animation.core.animateDpAsState(
        (item + gap) * selected.coerceAtLeast(0), spring(dampingRatio = 0.75f, stiffness = 500f), label = "navx",
    )
    Box(
        modifier
            .clip(EdgeTabShape(flare = 18.dp, radius = 24.dp))
            .background(Color.Black)
            .navigationBarsPadding()
            .padding(start = 26.dp, end = 26.dp, top = 8.dp, bottom = 8.dp),
    ) {
        if (selected >= 0) {
            Box(Modifier.offset(x = x).size(item).clip(CircleShape).background(Color.White))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            items.forEachIndexed { i, (icon, label) ->
                val on = i == selected
                val fg by animateColorAsState(if (on) Color.Black else Hub.Muted, tween(220), label = "navfg")
                val bg by animateColorAsState(if (on) Color.Transparent else Color(0xFF1A1A1C), tween(220), label = "navbg")
                Box(
                    Modifier
                        .size(item)
                        .clip(CircleShape)
                        .background(bg)
                        .clickable { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// ===================== Interruptor com brilho (ON/OFF) =====================

@Composable
fun GlowToggle(checked: Boolean, onChange: (Boolean) -> Unit, color: Color = Hub.Orange) {
    val t by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.68f), label = "toggle")
    Box(
        Modifier
            .size(width = 112.dp, height = 50.dp)
            .clip(CircleShape)
            .background(Color(0xFF0D0D0E))
            .border(1.dp, Color(0x22FFFFFF), CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onChange(!checked) },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = 4.dp.toPx()
            val d = size.height - pad * 2
            val x = pad + (size.width - d - pad * 2) * t
            val cx = x + d / 2
            // brilho atrás do botão
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = 0.9f * t), color.copy(alpha = 0f)), Offset(cx, size.height / 2), d),
                radius = d, center = Offset(cx, size.height / 2),
            )
            // botão de vidro
            drawCircle(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.55f + 0.2f * t), Color.White.copy(alpha = 0.18f)),
                    startY = 0f, endY = size.height,
                ),
                radius = d / 2, center = Offset(cx, size.height / 2),
            )
            // pontinhos do botão
            val dot = 1.6.dp.toPx()
            for (ix in -1..1) for (iy in -1..1) {
                drawCircle(
                    Color.White.copy(alpha = 0.6f), dot,
                    Offset(cx + ix * dot * 4, size.height / 2 + iy * dot * 4),
                )
            }
        }
        Text(
            if (checked) "ON" else "OFF",
            color = if (checked) Hub.Text else Hub.Muted,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            modifier = Modifier
                .align(if (checked) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 16.dp),
        )
    }
}

// ===================== Textos e campos =====================

@Composable
fun Label(text: String, color: Color = Hub.Muted, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        color = color,
        fontFamily = Mono,
        fontSize = 11.sp,
        letterSpacing = 1.5.sp,
        modifier = modifier,
    )
}

@Composable
fun ScreenTitle(small: String, big: String) {
    Column(Modifier.padding(top = 8.dp, bottom = 18.dp)) {
        Label(small)
        Spacer(Modifier.height(4.dp))
        Text(big, color = Hub.Text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
    }
}

@Composable
fun InputBar(
    hint: String,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    var text by remember { mutableStateOf("") }
    fun send() {
        if (text.isNotBlank()) { onSubmit(text); text = "" }
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xFF161618))
            .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(26.dp))
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text(hint, color = Hub.Faint, fontSize = 16.sp)
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = Hub.Text, fontSize = 16.sp),
                cursorBrush = SolidColor(Hub.Text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { send() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.width(8.dp))
        trailing?.invoke()
        SquareButton(Icons.Rounded.Add, "Adicionar") { send() }
    }
}

@Composable
fun SquareButton(icon: ImageVector, desc: String, bg: Color = Color.Black, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF2A2A2C), bg)))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp))
    }
}

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}


/**
 * Repete [block] só enquanto o app está na tela. Quando você sai do app, a repetição para
 * (antes ficava rodando escondida e gastava bateria).
 */
@Composable
fun WhileVisible(key: Any? = Unit, block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner, key) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED, block)
    }
}
