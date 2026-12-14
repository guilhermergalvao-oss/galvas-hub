package com.galvas.hub.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.system.Focus
import com.galvas.hub.system.Modes
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import kotlinx.coroutines.delay

/** Modo foco: timer de estudo que silencia o celular, esconde as redes da barra lateral e conta na sequência. */
@Composable
fun FocusScreen(vm: HubViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var end by remember { mutableLongStateOf(Focus.endAt(ctx)) }
    var total by remember { mutableIntStateOf(Focus.minutes(ctx)) }
    var choice by remember { mutableIntStateOf(25) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var today by remember { mutableStateOf(Focus.today(ctx)) }
    var warn by remember { mutableStateOf(false) }
    val active = end > now

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            val e = Focus.endAt(ctx)
            if (e != end) { end = e; today = Focus.today(ctx); vm.reload() }
            delay(500)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
                Spacer(Modifier.width(14.dp))
                Column {
                    Label("Estudar sem distração")
                    Text("Modo foco", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
            }
        }
        item {
            val left = (end - now).coerceAtLeast(0)
            val frac = if (active) left / (total * 60_000f) else 1f
            Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(20.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = size.minDimension * 0.07f
                    val r = size.minDimension / 2 - sw
                    val tl = Offset(center.x - r, center.y - r)
                    drawCircle(Brush.radialGradient(listOf(Hub.Purple.copy(alpha = if (active) 0.35f else 0.12f), Color.Transparent)), r * 1.3f)
                    drawArc(Color(0xFF232325), 0f, 360f, false, tl, Size(r * 2, r * 2), style = Stroke(sw))
                    drawArc(Brush.sweepGradient(listOf(Hub.Purple, Hub.Pink, Hub.Purple)), -90f, 360f * frac, false, tl, Size(r * 2, r * 2),
                        style = Stroke(sw, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val shown = if (active) left else choice * 60_000L
                    Text("%02d:%02d".format(shown / 60_000, (shown / 1000) % 60), color = Hub.Text, fontSize = 64.sp, fontFamily = Mono)
                    Text(if (active) "focando…" else "pronto para começar", color = Hub.Muted, fontSize = 14.sp)
                }
            }
        }
        if (!active) item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(15, 25, 50).forEach { m ->
                    val on = choice == m
                    Box(
                        Modifier.weight(1f).height(48.dp).clip(CircleShape).background(if (on) Color.White else Color(0xFF1C1C1E))
                            .clickable { choice = m },
                        contentAlignment = Alignment.Center,
                    ) { Text("$m min", color = if (on) Color.Black else Hub.Text, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        item {
            if (active) PillButton("Parar (não conta na sequência)", Color(0xFF232325), Hub.Pink, Modifier.fillMaxWidth()) {
                Focus.cancel(ctx); end = 0
            } else PillButton("Começar foco", Color.White, Color.Black, Modifier.fillMaxWidth()) {
                warn = !Focus.start(ctx, choice); total = choice; end = Focus.endAt(ctx)
            }
        }
        if (warn) item {
            GlassCard(radius = 24.dp, padding = 16.dp) {
                Text("O timer está rodando, mas não consegui silenciar o celular.", color = Hub.Text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("Libere o \"Não perturbe\" para o Galvas Hub e ele silencia sozinho nas próximas vezes.", color = Hub.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                PillButton("Liberar Não perturbe", Color.White, Color.Black) { Modes.openAccess(ctx) }
            }
        }
        item {
            GlassCard(radius = 24.dp, padding = 16.dp) {
                Label("Hoje", Hub.Text)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (today.first == 0) "Nenhum foco ainda hoje." else "${today.first} foco${if (today.first > 1) "s" else ""} · ${today.second} minutos de estudo",
                    color = Hub.Text, fontSize = 17.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Enquanto o foco roda: o celular fica em Não perturbe, as redes sociais somem da barra lateral e, quando o tempo acaba, " +
                        "ele marca o hábito \"Foco\" e conta na sua sequência. Também dá para falar: \"modo foco de 50 minutos\".",
                    color = Hub.Muted, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
        }
    }
}
