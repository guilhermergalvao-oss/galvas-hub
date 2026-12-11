package com.galvas.hub.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.system.DesktopLink
import com.galvas.hub.ui.theme.Hub
import kotlin.math.sin

/**
 * Efeito de "migração" no celular: quando o notebook abre o Hub,
 * vários cards saem da tela do celular e voam para o notebook lá em cima.
 */
@Composable
fun MigrationOverlay() {
    val tick = DesktopLink.migrateTick
    var lastSeen by remember { mutableIntStateOf(tick) }
    val p = remember { Animatable(0f) }
    var show by remember { mutableStateOf(false) }

    LaunchedEffect(tick) {
        if (tick == lastSeen) return@LaunchedEffect
        lastSeen = tick
        show = true
        p.snapTo(0f)
        p.animateTo(1f, tween(2400, easing = FastOutSlowInEasing))
        show = false
    }
    if (!show) return

    val t = p.value
    val fadeIn = (t / 0.12f).coerceIn(0f, 1f)
    val fadeOut = (1f - (t - 0.85f) / 0.15f).coerceIn(0f, 1f)
    val a = fadeIn * fadeOut
    val colors = listOf(Hub.Orange, Hub.Green, Hub.Purple, Hub.Pink, Hub.Yellow, Hub.Blue, Hub.Green, Hub.Orange)

    Box(Modifier.fillMaxSize().alpha(a).background(Color(0xE6070708))) {
        Canvas(Modifier.fillMaxSize()) {
            val target = Offset(size.width / 2, size.height * 0.2f)
            // brilho no notebook
            val glow = (0.4f + 0.6f * ((t - 0.3f) / 0.4f).coerceIn(0f, 1f))
            drawCircle(Brush.radialGradient(listOf(Hub.Orange.copy(alpha = 0.5f * glow), Color.Transparent), target, size.width * 0.6f), size.width * 0.6f, target)
            // cards voando (cada um sai com um pouco de atraso)
            colors.forEachIndexed { i, c ->
                val col = i % 2
                val row = i / 2
                val start = Offset(size.width * (0.3f + 0.4f * col), size.height * (0.45f + 0.12f * row))
                val local = ((t - 0.12f - i * 0.05f) / 0.5f).coerceIn(0f, 1f)
                val e = 1f - (1f - local) * (1f - local) * (1f - local)
                val curve = sin(local * Math.PI).toFloat() * (if (col == 0) -60f else 60f)
                val pos = Offset(start.x + (target.x - start.x) * e + curve, start.y + (target.y - start.y) * e)
                val s = 1f - 0.85f * e
                val w = size.width * 0.36f * s
                val h = size.height * 0.09f * s
                val alpha = 1f - local * 0.7f
                // rastro
                for (k in 1..4) {
                    val back = (e - k * 0.04f).coerceAtLeast(0f)
                    val tp = Offset(start.x + (target.x - start.x) * back, start.y + (target.y - start.y) * back)
                    drawCircle(c.copy(alpha = 0.18f * alpha / k), 10f * s + 4f, tp)
                }
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color(0xFF1E1E20), Color(0xFF111112)), pos.y - h / 2, pos.y + h / 2),
                    Offset(pos.x - w / 2, pos.y - h / 2), Size(w, h), CornerRadius(26f * s + 6f), alpha = alpha,
                )
                drawRoundRect(c.copy(alpha = alpha), Offset(pos.x - w / 2 + 14f * s, pos.y - h / 2 + 14f * s), Size(w * 0.35f, 8f * s + 2f), CornerRadius(8f))
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 110.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Rounded.Laptop, null, tint = Color.White,
                modifier = Modifier.size(84.dp).scale(0.9f + 0.15f * ((t - 0.4f) / 0.3f).coerceIn(0f, 1f)),
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 90.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (t < 0.7f) "Migrando para o notebook…" else "Aberto no notebook ✨",
                color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(DesktopLink.lastVia?.let { "Conectado pelo $it" } ?: "", color = Hub.Muted, fontSize = 14.sp)
        }
    }
}
