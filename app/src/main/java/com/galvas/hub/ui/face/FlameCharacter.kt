package com.galvas.hub.ui.face

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.galvas.hub.R
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** O que o personagem está fazendo. */
enum class FaceMode { IDLE, LISTENING, THINKING, SPEAKING }

/**
 * Desenha a imagem exatamente como ela é, mas com o FOGO balançando:
 * a imagem é desenhada em fatias horizontais, e só a parte de cima (o fogo)
 * é deslocada para os lados como uma chama. [flameTop] = até onde vai o fogo (0..1 da altura).
 */
private fun DrawScope.drawWithFlame(
    img: ImageBitmap,
    left: Float,
    top: Float,
    w: Float,
    h: Float,
    t: Float,
    amp: Float,          // 0 = parado (imagem original), 1 = fogo bem agitado
    flameTop: Float,
    stretch: Float = 0f, // o fogo "sobe" um pouco quando fala
    alpha: Float = 1f,
    filter: ColorFilter? = null,
) {
    if (amp <= 0.001f && stretch <= 0.001f) {
        drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(left.roundToInt(), top.roundToInt()),
            IntSize(w.roundToInt(), h.roundToInt()), alpha = alpha, colorFilter = filter)
        return
    }
    // fatias sem sobreposição (senão aparecem linhas no brilho)
    val n = (h / 2.5f).toInt().coerceIn(56, 240) // fatias finas: as bordas do fogo ficam lisas, sem "degraus"
    fun weight(f: Float) = ((flameTop - f) / flameTop).coerceIn(0f, 1f)
    fun yDst(i: Int): Float { val f = i / n.toFloat(); return top + h * f - stretch * weight(f) * h * 0.05f }
    for (i in 0 until n) {
        val f = i / n.toFloat()
        val wgt = weight(f)
        val wave = sin(t * 9f + f * 14f) * 0.6f + sin(t * 5.3f + f * 23f) * 0.4f
        val dx = wave * amp * wgt * wgt * w * 0.035f
        val sy0 = (img.height * i / n.toFloat()).roundToInt()
        val sy1 = (img.height * (i + 1) / n.toFloat()).roundToInt()
        val y0 = yDst(i).roundToInt()
        val y1 = yDst(i + 1).roundToInt()
        if (sy1 <= sy0 || y1 <= y0) continue
        drawImage(
            img,
            IntOffset(0, sy0), IntSize(img.width, sy1 - sy0),
            IntOffset((left + dx).roundToInt(), y0), IntSize(w.roundToInt(), y1 - y0),
            alpha = alpha, colorFilter = filter,
        )
    }
}

/**
 * Personagem da IA (imagem 1, sem alterar o desenho).
 * Amarelo = normal. Roxo = quando deu erro / não entendeu.
 * Falando: o fogo balança e o brilho pulsa a cada palavra.
 */
@Composable
fun FlameCharacter(
    modifier: Modifier,
    mode: FaceMode,
    sad: Boolean = false,
    level: Float = 0f,
    wordTick: Int = 0,
) {
    // personagem da IA = desenho do pet (troca pedida). Triste/erro = fogo roxo.
    val img = ImageBitmap.imageResource(R.drawable.pet_flame)
    val purple = remember {
        ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
            0.20f, 0.45f, 0.10f, 0f, 20f,
            0.08f, 0.18f, 0.04f, 0f, 0f,
            0.35f, 0.70f, 0.20f, 0f, 40f,
            0f, 0f, 0f, 1f, 0f,
        )))
    }
    val glowColor = if (sad) Color(0xFF7B2CFF) else Color(0xFFFF8A2A)

    val inf = rememberInfiniteTransition(label = "flame")
    val t by inf.animateFloat(0f, (2 * PI * 10).toFloat(), infiniteRepeatable(tween(60_000, easing = LinearEasing)), label = "t")

    // intensidade do fogo
    val target = when (mode) {
        FaceMode.SPEAKING -> 1f
        FaceMode.LISTENING -> 0.25f + 0.5f * level
        FaceMode.THINKING -> 0.3f
        FaceMode.IDLE -> 0f
    }
    val amp by animateFloatAsState(target, tween(250), label = "amp")
    // pulso a cada palavra falada
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(wordTick) {
        if (mode == FaceMode.SPEAKING) { pulse.snapTo(1f); pulse.animateTo(0f, tween(320)) }
    }
    // entrada
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 200f)) }

    Canvas(modifier) {
        val s = min(size.width * 0.9f / img.width, size.height * 0.92f / img.height) * (0.85f + 0.15f * enter.value)
        val w = img.width * s
        // falando: o corpo "respira" a cada palavra (estica pra cima e volta), como se estivesse falando
        val talk = if (mode == FaceMode.SPEAKING) 0.035f * (0.5f + 0.5f * sin(t * 22f)) + 0.05f * pulse.value else 0f
        val h = img.height * s * (1f + talk)
        val baseH = img.height * s
        val float = sin(t * 1.2f) * baseH * 0.015f
        val left = (size.width - w) / 2
        val top = (size.height - baseH) / 2 + float - (h - baseH)

        // brilho atrás (mais forte quando fala)
        val g = 0.18f + 0.22f * amp + 0.25f * pulse.value
        val c = Offset(size.width / 2, top + h * 0.5f)
        drawCircle(Brush.radialGradient(listOf(glowColor.copy(alpha = g), Color.Transparent), c, w * 0.85f), w * 0.85f, c)

        drawWithFlame(img, left, top, w, h, t, amp + pulse.value * 0.8f, flameTop = 0.38f, stretch = amp * 0.7f + pulse.value * 0.6f,
            filter = if (sad) purple else null)
    }
}

/**
 * Pet da sequência (imagem 3, sem alterar o desenho).
 * Quanto maior a sequência, mais forte o fogo da cabeça e o brilho.
 * Sequência 0: o pet fica apagadinho (sem cor).
 */
@Composable
fun StreakPet(modifier: Modifier, streak: Int) {
    // sequência = desenho que era da IA (troca pedida): amarelo com sequência, roxo quando zerou
    val img = ImageBitmap.imageResource(if (streak > 0) R.drawable.ai_happy else R.drawable.ai_sad)
    val inf = rememberInfiniteTransition(label = "pet")
    val t by inf.animateFloat(0f, (2 * PI * 10).toFloat(), infiniteRepeatable(tween(60_000, easing = LinearEasing)), label = "t")
    val level = when {
        streak <= 0 -> 0f
        streak < 3 -> 0.25f
        streak < 7 -> 0.45f
        streak < 14 -> 0.65f
        streak < 30 -> 0.85f
        else -> 1f
    }
    val gray = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.1f) }) }
    Canvas(modifier) {
        val s = min(size.width / img.width, size.height / img.height)
        val w = img.width * s
        val h = img.height * s
        val left = (size.width - w) / 2
        val top = (size.height - h) / 2
        if (level > 0f) {
            val c = Offset(left + w * 0.5f, top + h * 0.4f)
            val r = w * (0.35f + 0.25f * level) * (1f + 0.06f * sin(t * 3))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC400).copy(alpha = 0.25f + 0.35f * level), Color.Transparent), c, r), r, c)
        }
        drawWithFlame(
            img, left, top, w, h, t,
            amp = 0.15f + level * 0.85f, flameTop = 0.40f, stretch = level * 0.4f,
        )
    }
}
