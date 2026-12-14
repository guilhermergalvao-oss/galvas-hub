package com.galvas.hub.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.galvas.hub.data.Habit
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PTH = Locale("pt", "BR")
private val EMOJIS = listOf("💧", "📖", "🐶", "🧠", "✋", "🏋️", "🏃", "🧘", "🥗", "🛏️", "🎸", "🔧", "🙏", "💰")

@Composable
fun HabitsScreen(vm: HubViewModel) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // seletor: Hábitos / Humor
        Row(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).clip(CircleShape).background(Color(0xFF141416))
                .border(1.dp, Color(0x14FFFFFF), CircleShape).padding(4.dp),
        ) {
            listOf("Hábitos", "Humor").forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(if (tab == i) Color.White else Color.Transparent)
                        .clickable { tab = i }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = if (tab == i) Color.Black else Hub.Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
            }
        }
        if (tab == 0) HabitsGrid(vm) else MoodScreen(vm)
    }
}

@Composable
private fun HabitsGrid(vm: HubViewModel) {
    var adding by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Long?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 130.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Hábitos", color = Hub.Text, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp, modifier = Modifier.weight(1f))
                Row(
                    Modifier.clip(CircleShape).background(Color(0xFF1C1C1E)).border(1.dp, Color(0x1FFFFFFF), CircleShape)
                        .clickable { adding = true }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Novo", color = Hub.Text, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Rounded.AddBox, null, tint = Hub.Text, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (vm.habits.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Empty("Toque em \"Novo\" para criar seu primeiro hábito.") }
        }
        items(vm.habits, key = { it.id }) { h ->
            HabitTile(h, vm.today(), onOpen = { detail = h.id }, onCheck = { vm.checkIn(h.id) }, onUndo = { vm.undoCheckIn(h.id) })
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(4.dp)) }
        item(span = { GridItemSpan(maxLineSpan) }) { StreakCard(vm) }
        item(span = { GridItemSpan(maxLineSpan) }) { WeekCard(vm) }
        item(span = { GridItemSpan(maxLineSpan) }) { ReminderCard(vm) }
    }

    if (adding) NewHabitDialog(onCreate = { n, icon, c -> vm.addHabit(n, c, icon); adding = false }, onClose = { adding = false })
    detail?.let { id ->
        val h = vm.habits.firstOrNull { it.id == id }
        if (h == null) detail = null else HabitDetail(vm, h) { detail = null }
    }
}

/** Cor de cada quadradinho conforme quantos check-ins teve no dia. */
private fun cellColor(base: Color, count: Int): Color = when {
    count <= 0 -> base.copy(alpha = 0.14f)
    count == 1 -> base.copy(alpha = 0.62f)
    count == 2 -> base.copy(alpha = 0.85f)
    else -> lerp(base, Color.White, 0.35f)
}

/** Mapa de quadradinhos: colunas = semanas, linhas = dias da semana (seg..dom). */
@Composable
private fun Heatmap(h: Habit, today: Long, weeks: Int, modifier: Modifier, gap: Float = 0.18f) {
    val base = Color(h.color.toInt())
    val dowToday = LocalDate.ofEpochDay(today).dayOfWeek.value - 1 // 0 = segunda
    val lastMonday = today - dowToday
    Canvas(modifier) {
        val cell = minOf(size.width / (weeks + (weeks - 1) * gap), size.height / (7 + 6 * gap))
        val step = cell * (1 + gap)
        val ox = (size.width - (weeks * step - cell * gap)) / 2
        for (w in 0 until weeks) {
            for (d in 0..6) {
                val day = lastMonday - (weeks - 1 - w) * 7 + d
                if (day > today) continue
                val c = h.countOn(day)
                val tl = Offset(ox + w * step, d * step)
                drawRoundRect(cellColor(base, c), tl, Size(cell, cell), CornerRadius(cell * 0.22f))
                if (day == today) drawRoundRect(Color.White.copy(alpha = 0.8f), tl, Size(cell, cell), CornerRadius(cell * 0.22f), style = Stroke(cell * 0.1f))
            }
        }
    }
}

@Composable
private fun HabitTile(h: Habit, today: Long, onOpen: () -> Unit, onCheck: () -> Unit, onUndo: () -> Unit) {
    val base = Color(h.color.toInt())
    val count = h.countOn(today)
    Column(
        Modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(lerp(Color(0xFF111112), base, 0.30f), lerp(Color(0xFF0D0D0E), base, 0.16f))))
            .border(1.dp, base.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
            .clickable(onClick = onOpen)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(h.icon.ifBlank { "●" }, fontSize = 16.sp, color = base)
            Spacer(Modifier.width(6.dp))
            Text(h.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Heatmap(h, today, 9, Modifier.fillMaxWidth().aspectRatio(9f / 7f))
        Spacer(Modifier.height(10.dp))
        // botão: Check-In / ✓ / ✓ x N  (segure para desfazer)
        Box(
            Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(CircleShape)
                .background(if (count == 0) Color.White.copy(alpha = 0.72f) else base.copy(alpha = 0.28f))
                .pointerInput(h.id) { detectTapGestures(onTap = { onCheck() }, onLongPress = { onUndo() }) },
            contentAlignment = Alignment.Center,
        ) {
            if (count == 0) {
                Text("Check-In", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(15.dp))
                    }
                    if (count > 1) Text("  x $count", color = Color.White, fontSize = 15.sp, fontFamily = Mono)
                }
            }
        }
    }
}

// ===================== Detalhes do hábito =====================

@Composable
private fun HabitDetail(vm: HubViewModel, h: Habit, onClose: () -> Unit) {
    val base = Color(h.color.toInt())
    val today = vm.today()
    val last30 = (0..29).count { h.doneOn(today - it) }
    val avgMin = h.times.values.takeIf { it.isNotEmpty() }?.average()?.toInt()
    val start = h.days.minOrNull() ?: today
    var confirmDelete by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF0B0B0C)).statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable { confirmDelete = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Delete, "Apagar", tint = Hub.Muted, modifier = Modifier.size(20.dp))
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(h.icon.ifBlank { "●" }, color = base, fontSize = 18.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(h.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Fechar", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if (confirmDelete) {
                Spacer(Modifier.height(10.dp))
                GlassCard(glow = Hub.Pink) {
                    Text("Apagar \"${h.name}\" e todo o histórico?", color = Hub.Text)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Cancelar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { confirmDelete = false }
                        PillButton("Apagar", Hub.Pink, Color.White, Modifier.weight(1f)) { vm.deleteHabit(h.id); onClose() }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            // mapa grande, com os dias da semana
            Column(
                Modifier.clip(RoundedCornerShape(28.dp))
                    .background(Brush.verticalGradient(listOf(lerp(Color(0xFF111112), base, 0.32f), lerp(Color(0xFF0D0D0E), base, 0.18f))))
                    .padding(14.dp),
            ) {
                Row {
                    Column(Modifier.padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        listOf("S", "T", "Q", "Q", "S", "S", "D").forEach { Text(it, color = Hub.Muted, fontSize = 10.sp, fontFamily = Mono, modifier = Modifier.height(15.5.dp)) }
                    }
                    Heatmap(h, today, 20, Modifier.weight(1f).height(124.dp), gap = 0.25f)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    LocalDate.ofEpochDay(today - 139).format(DateTimeFormatter.ofPattern("d MMM", PTH)) + " – " +
                        LocalDate.ofEpochDay(today).format(DateTimeFormatter.ofPattern("d MMM yyyy", PTH)),
                    color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontFamily = Mono,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatBox("Sequência", "${h.streak(today)}", "Maior: ${h.longest()}", base, Modifier.weight(1f))
                StatBox("Total de check-ins", "${h.total()}", "Desde " + LocalDate.ofEpochDay(start).format(DateTimeFormatter.ofPattern("d MMM", PTH)), base, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatBox("Horário médio", avgMin?.let { "%d:%02d".format(it / 60, it % 60) } ?: "--", "dos check-ins", base, Modifier.weight(1f))
                StatBox("Meta (30 dias)", "${last30 * 100 / 30}%", null, base, Modifier.weight(1f), progress = last30 / 30f)
            }
            Spacer(Modifier.height(18.dp))
            Label("Registros", Hub.Text)
            Spacer(Modifier.height(8.dp))
            // check-ins por mês (últimos 6 meses)
            (0..5).forEach { m ->
                val month = LocalDate.ofEpochDay(today).withDayOfMonth(1).minusMonths(m.toLong())
                val from = month.toEpochDay()
                val to = month.plusMonths(1).toEpochDay()
                val n = h.days.filter { it in from until to }.sumOf { h.counts[it] ?: 1 }
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", PTH)).replaceFirstChar { it.uppercase() }, color = Hub.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("$n", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 9.dp, vertical = 2.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Desfazer hoje", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { vm.undoCheckIn(h.id) }
                PillButton("Check-In", Color.White, Color.Black, Modifier.weight(1f)) { vm.checkIn(h.id) }
            }
        }
    }
}

@Composable
private fun StatBox(title: String, value: String, sub: String?, color: Color, modifier: Modifier, progress: Float? = null) {
    Column(
        modifier.clip(RoundedCornerShape(26.dp)).background(Brush.verticalGradient(listOf(Color(0xFF1C1C1E), Color(0xFF121213))))
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(26.dp)).padding(14.dp),
    ) {
        Text(title, color = Hub.Muted, fontSize = 12.sp)
        Text(value, color = color, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        if (sub != null) Text(sub, color = Hub.Faint, fontSize = 11.sp)
        if (progress != null) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0xFF2A2A2C))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
            }
        }
    }
}

@Composable
private fun NewHabitDialog(onCreate: (String, String, Long) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("💧") }
    var color by remember { mutableStateOf(0) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF121213))
                .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(30.dp)).padding(20.dp),
        ) {
            Text("Novo hábito", color = Hub.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (name.isEmpty()) Text("Nome (ex: Beber água, Treino, Ler)", color = Hub.Faint, fontSize = 14.sp)
                BasicTextField(name, { name = it }, singleLine = true, textStyle = TextStyle(color = Hub.Text, fontSize = 15.sp),
                    cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
            Label("Ícone")
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems(EMOJIS) { e ->
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (e == icon) Color.White.copy(alpha = 0.2f) else Color(0xFF1C1C1E))
                            .border(1.dp, if (e == icon) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { icon = e },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 18.sp) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Label("Cor")
                Hub.Accents.forEachIndexed { i, c ->
                    Box(
                        Modifier.size(if (i == color) 28.dp else 22.dp).clip(CircleShape).background(c)
                            .border(2.dp, if (i == color) Color.White else Color.Transparent, CircleShape)
                            .clickable { color = i },
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancelar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { onClose() }
                PillButton("Criar", Color.White, Color.Black, Modifier.weight(1f)) {
                    if (name.isNotBlank()) onCreate(name, icon, Hub.Accents[color].toArgb().toLong())
                }
            }
        }
    }
}
