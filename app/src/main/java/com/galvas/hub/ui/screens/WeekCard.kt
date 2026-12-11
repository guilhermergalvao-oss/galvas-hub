package com.galvas.hub.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.ui.components.GlassCard
import com.galvas.hub.ui.components.Label
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import java.time.LocalDate

private val DAY = listOf("S", "T", "Q", "Q", "S", "S", "D")

/** Gráficos da semana: passos (linha com área, estilo "Statistic") e hábitos (barras). */
@Composable
fun WeekCard(vm: HubViewModel) {
    val today = vm.today()
    val days = (6 downTo 0).map { today - it }
    val hist = remember(vm.steps.steps.intValue) { vm.steps.history() }
    val steps = days.map { hist[it] ?: 0 }
    val habitPct = days.map { d ->
        if (vm.habits.isEmpty()) 0f else vm.habits.count { it.doneOn(d) } / vm.habits.size.toFloat()
    }
    val labels = days.map { DAY[LocalDate.ofEpochDay(it).dayOfWeek.value - 1] }
    val avg = steps.filter { it > 0 }.let { if (it.isEmpty()) 0 else it.sum() / it.size }
    val peakIdx = steps.indices.maxByOrNull { steps[it] } ?: 6

    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(900)) }

    GlassCard(radius = 32.dp, padding = 20.dp) {
        // ---------- Passos ----------
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ShowChart, null, tint = Hub.Yellow, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Label("Passos · 7 dias", Hub.Text)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(8.dp).clip(CircleShape).background(Hub.Yellow))
            Spacer(Modifier.width(6.dp))
            Text("média ${"%,d".format(avg).replace(',', '.')}", color = Hub.Muted, fontFamily = Mono, fontSize = 11.sp)
        }
        Spacer(Modifier.height(12.dp))
        if (!vm.steps.available.value) {
            Text("Sem sensor de passos neste celular.", color = Hub.Muted, fontSize = 13.sp)
        } else {
            val maxV = (steps.maxOrNull() ?: 0).coerceAtLeast(1000).toFloat()
            Box(Modifier.fillMaxWidth().height(130.dp)) {
                Canvas(Modifier.fillMaxSize().padding(top = 22.dp)) {
                    val w = size.width
                    val h = size.height
                    val stepX = w / 7f
                    val pts = steps.mapIndexed { i, v -> Offset((i + 0.5f) * stepX, h - (v / maxV) * h * grow.value) }
                    // área
                    val area = Path().apply {
                        moveTo(pts.first().x, h)
                        pts.forEach { lineTo(it.x, it.y) }
                        lineTo(pts.last().x, h)
                        close()
                    }
                    drawPath(area, Brush.verticalGradient(listOf(Hub.Yellow.copy(alpha = 0.45f), Color.Transparent)))
                    // linha
                    val line = Path().apply {
                        pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
                    }
                    drawPath(line, Hub.Yellow, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    // média tracejada
                    if (avg > 0) {
                        val y = h - (avg / maxV) * h
                        drawLine(
                            Color.White.copy(alpha = 0.35f), Offset(0f, y), Offset(w, y), 1.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                        )
                    }
                    // pico
                    drawCircle(Hub.Yellow, 5.dp.toPx(), pts[peakIdx])
                    drawCircle(Color.Black, 2.5.dp.toPx(), pts[peakIdx])
                }
                // etiqueta do pico
                val peak = steps[peakIdx]
                if (peak > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth(((peakIdx + 0.5f) / 7f + 0.07f).coerceIn(0.16f, 1f)),
                        contentAlignment = Alignment.TopEnd,
                    ) {
                        Text(
                            if (peak >= 1000) "%.1fk".format(peak / 1000f).replace('.', ',') else "$peak",
                            color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            DayLabels(labels)
        }

        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
        Spacer(Modifier.height(16.dp))

        // ---------- Hábitos ----------
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LocalFireDepartment, null, tint = Hub.Pink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Label("Hábitos cumpridos", Hub.Text)
            Spacer(Modifier.weight(1f))
            val weekPct = (habitPct.average() * 100).toInt()
            Text("$weekPct% na semana", color = Hub.Muted, fontFamily = Mono, fontSize = 11.sp)
        }
        Spacer(Modifier.height(12.dp))
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val slot = size.width / 7f
            val barW = slot * 0.42f
            habitPct.forEachIndexed { i, p ->
                val x = i * slot + (slot - barW) / 2
                // trilho
                drawRoundRect(Color(0xFF2A2A2C), Offset(x, 0f), Size(barW, size.height), CornerRadius(barW / 2))
                val bh = size.height * p * grow.value
                if (bh > 0f) {
                    val c = when {
                        p >= 1f -> Hub.Green
                        p >= 0.5f -> Hub.Yellow
                        else -> Hub.Pink
                    }
                    drawRoundRect(c, Offset(x, size.height - bh), Size(barW, bh), CornerRadius(barW / 2))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        DayLabels(labels)
    }
}

@Composable
private fun DayLabels(labels: List<String>) {
    Row(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, l ->
            Text(
                l, color = if (i == 6) Hub.Text else Hub.Muted, fontFamily = Mono, fontSize = 11.sp,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
