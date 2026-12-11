package com.galvas.hub.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.system.*
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// ===================== Card no estilo da referência (1.5 km / Exit 33) =====================

@Composable
fun NavCard(st: NavStatus, modifier: Modifier = Modifier, big: Boolean = true) {
    val (num, unit) = fmtDist(st.toNextM)
    val eta = LocalTime.now().plusSeconds(st.remainingS.toLong()).format(DateTimeFormatter.ofPattern("HH:mm"))
    val min = Math.round(st.remainingS / 60).coerceAtLeast(1)
    val (remNum, remUnit) = fmtDist(st.remainingM)
    val scale = if (big) 1f else 0.7f

    Row(
        modifier
            .clip(RoundedCornerShape(44.dp * scale))
            .background(Brush.verticalGradient(listOf(Color(0xFF1A1A1A), Color(0xFF0C0C0C))))
            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(44.dp * scale))
            .padding(14.dp * scale),
    ) {
        // ----- lado esquerdo: distância, seta e etiqueta -----
        Column(
            Modifier.weight(1.15f).fillMaxHeight().padding(top = 6.dp * scale, bottom = 4.dp * scale),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(num, color = Color.White, fontSize = 46.sp * scale, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                Text(" $unit", color = Color.White, fontSize = 40.sp * scale, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Canvas(Modifier.fillMaxSize().padding(vertical = 8.dp * scale)) { drawTurnArrow(st.step, scale) }
                if (st.step.type == "arrive") {
                    Icon(Icons.Rounded.Flag, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(64.dp * scale))
                }
            }
            Text(
                stepLabel(st.step),
                color = Color.White, fontSize = 22.sp * scale, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp * scale))
                    .background(Color(0xFF2FC85A))
                    .border(3.dp * scale, Color.White, RoundedCornerShape(14.dp * scale))
                    .padding(horizontal = 14.dp * scale, vertical = 4.dp * scale),
            )
        }
        Spacer(Modifier.width(10.dp * scale))
        // ----- lado direito: barra da viagem + chegada, minutos, km -----
        Row(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(34.dp * scale)).background(Color(0xFF333335))
                .padding(vertical = 26.dp * scale, horizontal = 16.dp * scale),
        ) {
            Canvas(Modifier.width(9.dp * scale).fillMaxHeight()) {
                val w = size.width
                val h = size.height
                val y = h * (1f - st.progress) // marcador: quanto falta fica colorido em cima
                drawRoundRect(Color(0xFF5A5A5C), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
                if (y > 0f) {
                    drawRoundRect(
                        Brush.verticalGradient(listOf(Color(0xFF2FC85A), Color(0xFF2FC85A), Color(0xFFFF9F0A)), 0f, y),
                        size = androidx.compose.ui.geometry.Size(w, y),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2),
                    )
                }
                // bolinha azul = você
                drawCircle(Brush.radialGradient(listOf(Color(0x883B9BFF), Color.Transparent), Offset(w / 2, y), w * 2.4f), w * 2.4f, Offset(w / 2, y))
                drawCircle(Color(0xFF1E7BFF), w * 1.25f, Offset(w / 2, y))
                drawCircle(Color.White, w * 1.25f, Offset(w / 2, y), style = Stroke(w * 0.35f))
            }
            Spacer(Modifier.width(14.dp * scale))
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
                NavStat(eta, "chegada", scale)
                NavStat("$min", "minutos", scale)
                NavStat(remNum, remUnit, scale)
            }
        }
    }
}

@Composable
private fun NavStat(value: String, label: String, scale: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, fontSize = 34.sp * scale, fontWeight = FontWeight.Bold, lineHeight = 34.sp * scale)
        Text(label, color = Color(0xFF9A9AA0), fontSize = 18.sp * scale, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp * scale)
    }
}

/** Desenha a seta da manobra (curva que some embaixo, como na referência). */
private fun DrawScope.drawTurnArrow(step: NavStep, scale: Float) {
    if (step.type == "arrive") return
    val w = size.width
    val h = size.height
    val left = step.modifier.contains("left")
    fun x(v: Float) = if (left) w - v * w else v * w
    // pontos da curva (P0 embaixo -> P3 ponta)
    val (p0, p1, p2, p3) = when {
        step.modifier == "uturn" -> listOf(Offset(x(0.62f), h), Offset(x(0.62f), h * 0.02f), Offset(x(0.28f), h * 0.02f), Offset(x(0.28f), h * 0.5f))
        step.modifier.startsWith("sharp") -> listOf(Offset(x(0.35f), h), Offset(x(0.35f), h * 0.15f), Offset(x(0.55f), h * 0.1f), Offset(x(0.78f), h * 0.45f))
        step.modifier.startsWith("slight") -> listOf(Offset(x(0.42f), h), Offset(x(0.42f), h * 0.55f), Offset(x(0.62f), h * 0.4f), Offset(x(0.66f), h * 0.08f))
        step.modifier == "right" || step.modifier == "left" ->
            listOf(Offset(x(0.38f), h), Offset(x(0.38f), h * 0.4f), Offset(x(0.5f), h * 0.22f), Offset(x(0.8f), h * 0.1f))
        else -> listOf(Offset(w * 0.5f, h), Offset(w * 0.5f, h * 0.6f), Offset(w * 0.5f, h * 0.35f), Offset(w * 0.5f, h * 0.08f))
    }
    val sw = 22.dp.toPx() * scale
    // faixa fantasma de fundo
    drawLine(Color.White.copy(alpha = 0.08f), Offset(p0.x, h), Offset(p0.x, h * 0.15f), sw * 0.9f, StrokeCap.Round)
    // corpo da seta
    val body = Path().apply { moveTo(p0.x, p0.y); cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y) }
    drawPath(
        body,
        Brush.verticalGradient(listOf(Color.White, Color.White, Color.White.copy(alpha = 0f)), 0f, h),
        style = Stroke(sw, cap = StrokeCap.Butt),
    )
    // ponta
    val ang = atan2((p3.y - p2.y).toDouble(), (p3.x - p2.x).toDouble())
    val len = sw * 1.5f
    val wid = sw * 1.25f
    val tip = Offset(p3.x + (cos(ang) * len * 0.75).toFloat(), p3.y + (sin(ang) * len * 0.75).toFloat())
    val base = Offset(p3.x - (cos(ang) * len * 0.25).toFloat(), p3.y - (sin(ang) * len * 0.25).toFloat())
    val nx = (-sin(ang)).toFloat()
    val ny = cos(ang).toFloat()
    val head = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(base.x + nx * wid, base.y + ny * wid)
        lineTo(base.x - nx * wid, base.y - ny * wid)
        close()
    }
    drawPath(head, Color.White)
}

// ===================== Tela de navegação =====================

@Composable
fun NavScreen(vm: HubViewModel, onBack: () -> Unit) {
    val nav = vm.nav
    var q by remember { mutableStateOf("") }
    var hasPerm by remember { mutableStateOf(nav.hasPermission()) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerm = nav.hasPermission()
    }
    BackHandler { onBack() }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
                Spacer(Modifier.width(14.dp))
                Column {
                    Label("Sem Google Maps · OpenStreetMap")
                    Text("Navegação", color = Hub.Text, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
            }
        }

        if (!hasPerm) {
            item {
                GlassCard(glow = Hub.Blue) {
                    Text("Permita a localização precisa para o app saber onde você está e guiar o caminho.", color = Hub.Text, fontSize = 15.sp)
                    Spacer(Modifier.height(12.dp))
                    PillButton("Permitir localização", Hub.Blue, Color.Black) {
                        perm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                }
            }
        }

        val st = nav.status
        if (nav.active) {
            item {
                if (st != null) {
                    NavCard(st, Modifier.fillMaxWidth().aspectRatio(1f))
                } else {
                    GlassCard { Text(nav.error ?: "Calculando a rota…", color = Hub.Text, fontSize = 15.sp) }
                }
            }
            if (st != null) {
                item {
                    GlassCard(radius = 26.dp, padding = 16.dp) {
                        Text(stepText(st.step), color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text("Indo para ${nav.destination?.name ?: ""}", color = Hub.Muted, fontSize = 13.sp)
                        if (st.offRoute) Text("Fora da rota — recalculando…", color = Hub.Orange, fontSize = 13.sp)
                        nav.error?.let { Text(it, color = Hub.Orange, fontSize = 13.sp) }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(if (nav.voiceOn) "Voz ligada" else "Voz desligada", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) {
                        nav.setVoice(!nav.voiceOn)
                    }
                    PillButton("Encerrar", Hub.Pink, Color.White, Modifier.weight(1f)) { nav.stop() }
                }
            }
        } else {
            if (nav.arrived) {
                item { GlassCard(glow = Hub.Green) { Text("Você chegou! 🏁", color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) } }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color(0xFF161618))
                        .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(26.dp))
                        .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text("Para onde? (endereço, lugar, cidade)", color = Hub.Faint, fontSize = 15.sp)
                        BasicTextField(
                            q, { q = it }, singleLine = true,
                            textStyle = TextStyle(color = Hub.Text, fontSize = 15.sp),
                            cursorBrush = SolidColor(Hub.Text),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { nav.search(q) }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    SquareButton(Icons.Rounded.Search, "Buscar") { nav.search(q) }
                }
            }
            if (nav.searching) item { Text("Procurando…", color = Hub.Muted, fontSize = 14.sp) }
            nav.error?.let { e -> item { Text(e, color = Hub.Orange, fontSize = 14.sp) } }
            items(nav.results) { p -> PlaceRow(p, Icons.Rounded.Place) { nav.start(p) } }
            val recent = nav.recent()
            if (nav.results.isEmpty() && recent.isNotEmpty()) {
                item { Label("Recentes", modifier = Modifier.padding(top = 6.dp)) }
                items(recent) { p -> PlaceRow(p, Icons.Rounded.History) { nav.start(p) } }
            }
            item {
                Text(
                    "Mapas: © colaboradores do OpenStreetMap. Rotas pelo servidor público do OSRM, feito para uso leve.",
                    color = Hub.Faint, fontSize = 11.sp, lineHeight = 15.sp,
                )
            }
        }
    }
}

@Composable
private fun PlaceRow(p: Place, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF18181A)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF26262A)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Hub.Blue, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = Hub.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.detail.isNotBlank()) Text(p.detail, color = Hub.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.Navigation, "Ir", tint = Hub.Green, modifier = Modifier.size(22.dp))
    }
}

// ===================== Card na tela inicial =====================

@Composable
fun NavHomeCard(vm: HubViewModel, onOpen: () -> Unit) {
    val st = vm.nav.status
    if (vm.nav.active && st != null) {
        NavCard(st, Modifier.fillMaxWidth().height(210.dp).clickable(onClick = onOpen), big = false)
    } else {
        GlassCard(radius = 30.dp, glow = Hub.Blue, onClick = onOpen) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Navigation, null, tint = Color.White)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Label("Navegação")
                    Text("Para onde vamos?", color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Icon(Icons.Rounded.ArrowForward, null, tint = Hub.Muted)
            }
        }
    }
}
