package com.galvas.hub.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.data.Store
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val PTM = Locale("pt", "BR")

// ===================== Dados =====================

data class MoodEntry(val id: Long, val time: Long, val level: Int, val tags: List<String>, val note: String) {
    val day get() = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
}

/** 1 = Péssimo … 5 = Muito bem */
val MoodNames = listOf("", "Péssimo", "Não muito bem", "Ok", "Bem", "Muito bem")
val MoodColors = listOf(Color.Gray, Color(0xFF3B6BFF), Color(0xFF39A7D6), Color(0xFFBDBDC2), Color(0xFF7CE84A), Color(0xFFF5C518))

private val DOING = listOf("Estudando", "Trabalhando", "Criando", "Treinando", "Descansando", "Jogando", "Saindo", "Em aula")
private val WHERE = listOf("Casa", "SENAI", "Trabalho", "Rua", "Academia", "Natureza")
private val WHO = listOf("Sozinho", "Família", "Amigos", "Namorada", "Colegas")

class MoodState(private val store: Store) {
    val list = mutableStateListOf<MoodEntry>().apply { addAll(load()) }

    private fun load(): List<MoodEntry> {
        val a = JSONArray(store.getString("moods", "[]"))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val t = o.optJSONArray("tags") ?: JSONArray()
            MoodEntry(o.getLong("id"), o.getLong("time"), o.getInt("level"), (0 until t.length()).map { t.getString(it) }, o.optString("note"))
        }.sortedByDescending { it.time }
    }

    private fun save() {
        store.putString("moods", JSONArray().apply {
            list.forEach { e ->
                put(JSONObject().put("id", e.id).put("time", e.time).put("level", e.level)
                    .put("tags", JSONArray(e.tags)).put("note", e.note))
            }
        }.toString())
    }

    fun add(level: Int, tags: List<String>, note: String) {
        val now = System.currentTimeMillis()
        list.add(0, MoodEntry(now, now, level, tags, note.trim()))
        save()
    }

    fun delete(id: Long) { list.removeAll { it.id == id }; save() }

    /** Média do humor de cada dia. */
    fun dayAvg(): Map<LocalDate, Float> = list.groupBy { it.day }.mapValues { (_, v) -> v.map { it.level }.average().toFloat() }
}

// ===================== Carinhas (cada humor tem um formato) =====================

@Composable
fun MoodBlob(level: Int, modifier: Modifier, animate: Boolean = false) {
    val inf = rememberInfiniteTransition(label = "blob")
    val t by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "t")
    val color = MoodColors[level.coerceIn(1, 5)]
    Canvas(modifier) {
        val wob = if (animate) sin(t) * 4f else 0f
        rotate(wob, center) { drawMood(level.coerceIn(1, 5), color) }
    }
}

private fun DrawScope.drawMood(level: Int, color: Color) {
    val s = min(size.width, size.height)
    val c = center
    val r = s * 0.42f
    val shape = Path()
    when (level) {
        5 -> { // flor/sol ondulado
            val n = 9
            for (i in 0..360) {
                val a = Math.toRadians(i.toDouble())
                val rr = r * (0.88f + 0.12f * cos(n * a).toFloat())
                val p = Offset(c.x + (cos(a) * rr).toFloat(), c.y + (sin(a) * rr).toFloat())
                if (i == 0) shape.moveTo(p.x, p.y) else shape.lineTo(p.x, p.y)
            }
            shape.close()
        }
        4 -> { // triângulo arredondado
            for (i in 0..360) {
                val a = Math.toRadians(i.toDouble() - 90)
                val rr = r * (0.86f + 0.14f * cos(3 * Math.toRadians(i.toDouble())).toFloat())
                val p = Offset(c.x + (cos(a) * rr).toFloat(), c.y + (sin(a) * rr).toFloat() + r * 0.06f)
                if (i == 0) shape.moveTo(p.x, p.y) else shape.lineTo(p.x, p.y)
            }
            shape.close()
        }
        3 -> shape.addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(c.x - r * 0.85f, c.y - r * 0.85f, c.x + r * 0.85f, c.y + r * 0.85f), CornerRadius(r * 0.35f)))
        2 -> shape.addOval(Rect(c.x - r, c.y - r * 0.8f, c.x + r, c.y + r * 0.8f))
        else -> { // gotinha caída
            shape.addOval(Rect(c.x - r * 0.85f, c.y - r * 0.75f, c.x + r * 0.85f, c.y + r * 0.9f))
        }
    }
    // brilho + borda grossa clara, como nas referências
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent), c, r * 1.4f), r * 1.4f, c)
    drawPath(shape, color.copy(alpha = 0.92f))
    drawPath(shape, lerp(color, Color.White, 0.45f), style = Stroke(s * 0.045f, join = StrokeJoin.Round))
    // rosto
    val ink = Color(0xFF111111)
    val eyeY = c.y - r * 0.12f
    drawRoundRect(ink, Offset(c.x - r * 0.32f, eyeY - r * 0.16f), Size(r * 0.13f, r * 0.3f), CornerRadius(r * 0.07f))
    drawRoundRect(ink, Offset(c.x + r * 0.19f, eyeY - r * 0.16f), Size(r * 0.13f, r * 0.3f), CornerRadius(r * 0.07f))
    val mouth = Path()
    val my = c.y + r * 0.3f
    val curve = when (level) { 5 -> 0.32f; 4 -> 0.22f; 3 -> 0f; 2 -> -0.12f; else -> -0.24f }
    mouth.moveTo(c.x - r * 0.3f, my)
    mouth.quadraticTo(c.x, my + r * curve, c.x + r * 0.3f, my)
    drawPath(mouth, ink, style = Stroke(s * 0.05f, cap = StrokeCap.Round))
}

// ===================== Tela =====================

@Composable
fun MoodScreen(vm: HubViewModel) {
    val ctx = LocalContext.current
    val mood = remember { MoodState(Store(ctx)) }
    var checking by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM", PTM)).replaceFirstChar { it.uppercase() },
                    color = Hub.Text, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp, modifier = Modifier.weight(1f))
                Row(
                    Modifier.clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("🔥", fontSize = 14.sp); Spacer(Modifier.width(4.dp))
                    Text("${mood.list.map { it.day }.distinct().size}", color = Hub.Text, fontFamily = Mono)
                }
            }
        }
        // botão grande de check-in
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF1E2A12), Color(0xFF151517))))
                    .border(1.dp, MoodColors[4].copy(alpha = 0.4f), RoundedCornerShape(28.dp))
                    .clickable { checking = true }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Como você está agora?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("Toque para registrar seu humor", color = Hub.Muted, fontSize = 13.sp)
                }
                MoodBlob(4, Modifier.size(56.dp), animate = true)
            }
        }
        // resumo do ano
        item { RecapCard(mood) }
        // humor da semana
        item { WeekMoodCard(mood) }
        // diário
        if (mood.list.isEmpty()) item { Empty("Nenhum registro ainda. Faça seu primeiro check-in de humor.") }
        items(mood.list.take(40), key = { it.id }) { e -> MoodRow(e) { mood.delete(e.id) } }
    }

    if (checking) MoodCheckIn(onDone = { lvl, tags, note -> mood.add(lvl, tags, note); checking = false }, onClose = { checking = false })
}

@Composable
private fun MoodRow(e: MoodEntry, onDelete: () -> Unit) {
    val z = Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault())
    val day = when (z.toLocalDate()) {
        LocalDate.now() -> "Hoje"
        LocalDate.now().minusDays(1) -> "Ontem"
        else -> z.format(DateTimeFormatter.ofPattern("d MMM", PTM))
    }
    val c = MoodColors[e.level]
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(lerp(Color(0xFF151516), c, 0.12f), Color(0xFF111112))))
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(26.dp)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$day " + z.format(DateTimeFormatter.ofPattern("HH:mm")), color = Hub.Muted, fontSize = 12.sp)
                Text(MoodNames[e.level], color = c, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            MoodBlob(e.level, Modifier.size(48.dp))
        }
        if (e.note.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(e.note, color = Hub.Text, fontSize = 14.sp) }
        if (e.tags.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                e.tags.forEach { Chip(it, false) {} }
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.Close, "Apagar", tint = Hub.Faint, modifier = Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onDelete).padding(5.dp))
            }
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, color: Color = MoodColors[4], onClick: () -> Unit) {
    Text(
        text, color = if (on) color else Hub.Text, fontSize = 13.sp,
        modifier = Modifier.clip(CircleShape).background(if (on) color.copy(alpha = 0.14f) else Color(0xFF232325))
            .border(1.dp, if (on) color else Color.Transparent, CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** Resumo do ano: um quadradinho por dia, na cor do humor. */
@Composable
private fun RecapCard(mood: MoodState) {
    val avg = mood.dayAvg()
    val year = LocalDate.now().year
    val first = LocalDate.of(year, 1, 1)
    val days = first.lengthOfYear()
    val overall = avg.values.takeIf { it.isNotEmpty() }?.average()?.roundToInt() ?: 3
    GlassCard(radius = 30.dp, padding = 16.dp) {
        Text("Resumo de $year", color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.9f)) {
            val cols = 27
            val rows = ceil(days / cols.toFloat()).toInt()
            val gap = 0.22f
            val cell = min(size.width / (cols + (cols - 1) * gap), size.height / (rows + (rows - 1) * gap))
            val step = cell * (1 + gap)
            for (i in 0 until days) {
                val d = first.plusDays(i.toLong())
                val v = avg[d]
                val col = if (v == null) Color(0xFF26262A) else MoodColors[v.roundToInt().coerceIn(1, 5)]
                drawRoundRect(col, Offset((i % cols) * step, (i / cols) * step), Size(cell, cell), CornerRadius(cell * 0.25f))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E)).padding(12.dp)) {
                Text("Média do ano", color = Hub.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                MoodBlob(overall, Modifier.size(52.dp))
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E)).padding(12.dp)) {
                Text("Registros", color = Hub.Muted, fontSize = 12.sp)
                Text("${mood.list.count { it.day.year == year }}", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Humor ao longo da semana (linha com pontos coloridos). */
@Composable
private fun WeekMoodCard(mood: MoodState) {
    val avg = mood.dayAvg()
    val days = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
    val vals = days.map { avg[it] }
    GlassCard(radius = 30.dp, padding = 16.dp) {
        Text("Humor na semana", color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.fillMaxWidth().height(130.dp)) {
            val stepX = size.width / 7f
            for (k in 1..5) {
                val y = size.height - (k - 1) / 4f * size.height * 0.85f - size.height * 0.07f
                drawLine(Color(0x14FFFFFF), Offset(0f, y), Offset(size.width, y), 1f)
            }
            val pts = vals.mapIndexedNotNull { i, v ->
                v?.let { Offset((i + 0.5f) * stepX, size.height - (it - 1) / 4f * size.height * 0.85f - size.height * 0.07f) to it }
            }
            if (pts.size >= 2) {
                val path = Path().apply {
                    moveTo(pts[0].first.x, pts[0].first.y)
                    for (i in 1 until pts.size) {
                        val a = pts[i - 1].first; val b = pts[i].first
                        val mx = (a.x + b.x) / 2
                        cubicTo(mx, a.y, mx, b.y, b.x, b.y)
                    }
                }
                drawPath(path, Brush.horizontalGradient(pts.map { MoodColors[it.second.roundToInt().coerceIn(1, 5)] }), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            }
            pts.forEach { (p, v) ->
                drawCircle(Color(0xFF111112), 7.dp.toPx(), p)
                drawCircle(MoodColors[v.roundToInt().coerceIn(1, 5)], 5.dp.toPx(), p)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            days.forEach { d ->
                Text(d.format(DateTimeFormatter.ofPattern("EEE", PTM)).take(3), color = Hub.Muted, fontSize = 11.sp, fontFamily = Mono,
                    modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

// ===================== Check-in de humor (com o medidor) =====================

@Composable
private fun MoodCheckIn(onDone: (Int, List<String>, String) -> Unit, onClose: () -> Unit) {
    var level by remember { mutableFloatStateOf(4f) }
    var step by remember { mutableStateOf(0) }
    val tags = remember { mutableStateListOf<String>() }
    var note by remember { mutableStateOf("") }
    val lvl = level.roundToInt().coerceIn(1, 5)
    val color by animateColorAsStateCompat(MoodColors[lvl])

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(Color.Black, color, 0.35f), Color(0xFF070708))))
                .statusBarsPadding().navigationBarsPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (step == 1) Icon(Icons.Rounded.ArrowBack, "Voltar", tint = Color.White,
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0x33000000)).clickable { step = 0 }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                Text(java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMM, HH:mm", PTM)), color = Hub.Muted, fontSize = 13.sp,
                    modifier = Modifier.clip(CircleShape).background(Color(0x33000000)).padding(horizontal = 12.dp, vertical = 6.dp))
                Spacer(Modifier.weight(1f))
                Icon(Icons.Rounded.Close, "Fechar", tint = Color.White,
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0x33000000)).clickable(onClick = onClose).padding(8.dp))
            }
            if (step == 0) {
                Spacer(Modifier.weight(1f))
                MoodBlob(lvl, Modifier.size(170.dp), animate = true)
                Spacer(Modifier.height(16.dp))
                Text(MoodNames[lvl], color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                // medidor em arco: arraste para os lados
                Canvas(
                    Modifier.fillMaxWidth().height(110.dp).pointerInput(Unit) {
                        detectHorizontalDragGestures { _, d -> level = (level + d / 90f).coerceIn(1f, 5f) }
                    },
                ) {
                    val cx = size.width / 2
                    val cy = size.height * 1.9f
                    val r = size.height * 1.7f
                    for (k in -40..40) {
                        val ang = Math.toRadians(-90.0 + k * 1.2 - (level - 3) * 12)
                        val major = k % 5 == 0
                        val len = if (major) 26f else 14f
                        val a = Offset(cx + (cos(ang) * r).toFloat(), cy + (sin(ang) * r).toFloat())
                        val b = Offset(cx + (cos(ang) * (r - len)).toFloat(), cy + (sin(ang) * (r - len)).toFloat())
                        val fade = 1f - abs(k) / 40f
                        drawLine(Color.White.copy(alpha = 0.2f + 0.6f * fade), a, b, if (major) 3f else 2f, StrokeCap.Round)
                    }
                    drawLine(color, Offset(cx, cy - r - 14f), Offset(cx, cy - r + 34f), 6f, StrokeCap.Round)
                }
                Spacer(Modifier.height(16.dp))
                PillButton("Continuar", Color.White, Color.Black, Modifier.fillMaxWidth()) { step = 1 }
            } else {
                Spacer(Modifier.height(16.dp))
                Text("Agora estou", color = Hub.Muted, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoodBlob(lvl, Modifier.size(30.dp)); Spacer(Modifier.width(6.dp))
                    Text(MoodNames[lvl], color = color, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(14.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0x22FFFFFF)).padding(14.dp)) {
                        if (note.isEmpty()) Text("Escreva alguma coisa…", color = Hub.Faint, fontSize = 14.sp)
                        BasicTextField(note, { note = it }, textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                            cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth())
                    }
                    listOf("O que você está fazendo?" to DOING, "Onde você está?" to WHERE, "Com quem?" to WHO).forEach { (q, opts) ->
                        Spacer(Modifier.height(16.dp))
                        Text(q, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        FlowRowCompat(opts) { o -> Chip(o, o in tags, color) { if (o in tags) tags.remove(o) else tags.add(o) } }
                    }
                }
                Spacer(Modifier.height(12.dp))
                PillButton("Concluir check-in", Color.White, Color.Black, Modifier.fillMaxWidth()) { onDone(lvl, tags.toList(), note) }
            }
        }
    }
}

@Composable
private fun animateColorAsStateCompat(c: Color) = androidx.compose.animation.animateColorAsState(c, tween(300), label = "moodColor")

/** Linha de chips que quebra para a próxima linha. */
@Composable
private fun FlowRowCompat(items: List<String>, content: @Composable (String) -> Unit) {
    // grupos de 3 por linha (simples e estável)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { content(it) } }
        }
    }
}
