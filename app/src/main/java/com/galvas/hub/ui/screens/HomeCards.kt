package com.galvas.hub.ui.screens

import kotlinx.coroutines.launch

import android.app.TimePickerDialog
import androidx.compose.foundation.*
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.system.Agenda
import com.galvas.hub.system.Alarms
import com.galvas.hub.system.CalEvent
import com.galvas.hub.system.weatherText
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PTBR = Locale("pt", "BR")

fun weatherIcon(code: Int): ImageVector = when (code) {
    0, 1 -> Icons.Rounded.WbSunny
    2 -> Icons.Rounded.WbCloudy
    3, 45, 48 -> Icons.Rounded.Cloud
    95, 96, 99 -> Icons.Rounded.Thunderstorm
    71, 73, 75, 77, 85, 86 -> Icons.Rounded.AcUnit
    else -> Icons.Rounded.WaterDrop
}

fun weatherColor(code: Int): Color = when (code) {
    0, 1 -> Hub.Orange
    2, 3, 45, 48 -> Color(0xFF9AA3B5)
    95, 96, 99 -> Hub.Purple
    else -> Hub.Blue
}

// ===================== Clima =====================

@Composable
fun WeatherCard(vm: HubViewModel) {
    val w = vm.weather.value
    val c = if (w != null) weatherColor(w.code) else Hub.Muted
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(36.dp))
            .background(Color(0xFF0A0A0B))
            .drawBehind {
                val o = Offset(size.width * 0.85f, 0f)
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.55f), Color.Transparent), o, size.width * 0.7f), size.width * 0.7f, o)
            }
            .border(1.dp, Brush.verticalGradient(listOf(c.copy(alpha = 0.45f), Color(0x10FFFFFF))), RoundedCornerShape(36.dp))
            .clickable { vm.refreshWeather(force = true) }
            .padding(22.dp),
    ) {
        if (w == null) {
            Column {
                Label("Clima")
                Spacer(Modifier.height(8.dp))
                Text(
                    if (vm.weatherLoading.value) "Buscando previsão…" else "Sem previsão. Toque para tentar de novo (precisa de internet).",
                    color = Hub.Muted, fontSize = 15.sp,
                )
            }
            return@Box
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocationOn, null, tint = Hub.Muted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Label(w.city)
                Spacer(Modifier.weight(1f))
                Icon(weatherIcon(w.code), null, tint = c, modifier = Modifier.size(30.dp))
            }
            Row(verticalAlignment = Alignment.Top) {
                Text("${w.temp}", color = Color.White, fontSize = 76.sp, fontWeight = FontWeight.Light, letterSpacing = (-4).sp)
                Text("°", color = Color.White, fontSize = 30.sp, modifier = Modifier.padding(top = 10.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.padding(top = 22.dp)) {
                    Text(weatherText(w.code), color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Text("Sensação ${w.feels}° · ${w.humidity}%", color = Hub.Muted, fontSize = 13.sp)
                    Text("↑${w.max}°  ↓${w.min}°  ☂ ${w.rainChance}%", color = Hub.Muted, fontFamily = Mono, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                w.hours.forEach { h ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(h.hour, color = Hub.Muted, fontFamily = Mono, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Icon(weatherIcon(h.code), null, tint = weatherColor(h.code), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.height(6.dp))
                        Text("${h.temp}°", color = Hub.Text, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

// ===================== Agenda =====================

@Composable
fun AgendaCard(vm: HubViewModel, askPermission: () -> Unit) {
    val ctx = LocalContext.current
    var toDelete by remember { mutableStateOf<CalEvent?>(null) }
    val writePerm = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok ->
        val e = toDelete
        if (ok && e != null) { Agenda.delete(ctx, e); toDelete = null; vm.refreshAgenda() }
    }
    GlassCard(radius = 32.dp, glow = Hub.Blue) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = Hub.Blue, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Label("Agenda", Hub.Text)
            Spacer(Modifier.weight(1f))
            SquareButton(Icons.Rounded.Add, "Novo compromisso") { Agenda.add(ctx) }
        }
        Spacer(Modifier.height(12.dp))
        when {
            !Agenda.hasPermission(ctx) -> {
                Text("Permita o acesso ao calendário para ver seus compromissos.", color = Hub.Muted, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.clip(CircleShape).background(Hub.Blue).clickable { askPermission() }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) { Text("Permitir", color = Color.Black, fontWeight = FontWeight.SemiBold) }
            }
            vm.events.isEmpty() -> Text("Nada marcado nos próximos 7 dias.", color = Hub.Muted, fontSize = 14.sp)
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.events.take(4).forEach { e ->
                    EventRow(e, onDelete = { toDelete = e }) { Agenda.open(ctx, e) }
                }
                toDelete?.let { e ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF2A1418)).padding(12.dp)) {
                        Text("Apagar \"${e.title}\" da agenda?", color = Hub.Text, fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton("Cancelar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { toDelete = null }
                            PillButton("Apagar", Hub.Pink, Color.White, Modifier.weight(1f)) {
                                if (Agenda.canDelete(ctx)) {
                                    Agenda.delete(ctx, e); toDelete = null; vm.refreshAgenda()
                                } else writePerm.launch(android.Manifest.permission.WRITE_CALENDAR)
                            }
                        }
                    }
                }
                if (vm.events.size > 4) {
                    Text("+ ${vm.events.size - 4} compromissos", color = Hub.Muted, fontFamily = Mono, fontSize = 12.sp)
                }
            }
        }
    }
}

fun eventWhen(e: CalEvent): String {
    val z = ZoneId.systemDefault()
    val d = Instant.ofEpochMilli(e.begin).atZone(z)
    val today = LocalDate.now()
    val day = when (d.toLocalDate()) {
        today -> "Hoje"
        today.plusDays(1) -> "Amanhã"
        else -> d.format(DateTimeFormatter.ofPattern("EEE dd", PTBR)).replace(".", "").replaceFirstChar { it.uppercase() }
    }
    return if (e.allDay) "$day · dia todo" else "$day · " + d.format(DateTimeFormatter.ofPattern("HH:mm"))
}

@Composable
private fun EventRow(e: CalEvent, onDelete: () -> Unit, onClick: () -> Unit) {
    val color = if (e.color != 0) Color(e.color) else Hub.Blue
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF18181A))
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(34.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = Hub.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                eventWhen(e) + if (e.location.isNotBlank()) " · ${e.location}" else "",
                color = Hub.Muted, fontFamily = Mono, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Rounded.DeleteOutline, "Apagar", tint = Hub.Faint,
            modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onDelete).padding(6.dp),
        )
    }
}

// ===================== Despertador e timer =====================

@Composable
fun AlarmCard(vm: HubViewModel) {
    val ctx = LocalContext.current
    val next = vm.nextAlarm.value
    var feedback by remember { mutableStateOf<String?>(null) }

    GlassCard(radius = 32.dp, glow = Hub.Yellow) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { Alarms.openAlarms(ctx) }) {
                Label("Próximo alarme")
                Spacer(Modifier.height(2.dp))
                if (next != null) {
                    val t = Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault())
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(t.format(DateTimeFormatter.ofPattern("HH:mm")), color = Hub.Text, fontSize = 40.sp, fontWeight = FontWeight.Light)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (t.toLocalDate() == LocalDate.now()) "hoje" else t.format(DateTimeFormatter.ofPattern("EEE", PTBR)).replace(".", ""),
                            color = Hub.Muted, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                } else {
                    Text("Nenhum", color = Hub.Muted, fontSize = 28.sp, fontWeight = FontWeight.Light)
                }
            }
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(Hub.Yellow).clickable {
                    val now = LocalDateTime.now()
                    TimePickerDialog(ctx, { _, h, m ->
                        val ok = Alarms.setAlarm(ctx, h, m)
                        feedback = if (ok) "Alarme criado para %02d:%02d".format(h, m) else "Não achei o app Relógio"
                        vm.refreshAgenda()
                    }, now.hour, now.minute, true).show()
                },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Alarm, "Novo alarme", tint = Color.Black, modifier = Modifier.size(26.dp)) }
        }
        Spacer(Modifier.height(14.dp))
        Label("Timer rápido")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 5, 10, 25).forEach { min ->
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(Color(0xFF1E1E20))
                        .border(1.dp, Color(0x1FFFFFFF), CircleShape)
                        .clickable {
                            val ok = Alarms.setTimer(ctx, min * 60, "Timer $min min")
                            feedback = if (ok) "Timer de $min min iniciado" else "Não achei o app Relógio"
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("$min min", color = Hub.Text, fontFamily = Mono, fontSize = 13.sp) }
            }
        }
        feedback?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = Hub.Yellow, fontSize = 13.sp)
        }
    }
}

// ===================== Backup =====================

@Composable
fun BackupCard(vm: HubViewModel) {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf<String?>(null) }

    val save = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        msg = try {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.exportJson().toByteArray()) }
            "Backup salvo. Guarde no Drive ou mande pra você mesmo."
        } catch (e: Exception) {
            "Não consegui salvar o backup."
        }
    }
    val open = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = try {
            ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } catch (e: Exception) { null }
        msg = if (text != null && vm.importJson(text)) "Dados restaurados!" else "Esse arquivo não é um backup válido."
    }

    GlassCard(radius = 28.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CloudUpload, null, tint = Hub.Muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Label("Backup dos dados")
        }
        Spacer(Modifier.height(6.dp))
        Text("Tarefas, notas e hábitos num arquivo para levar a outro celular.", color = Hub.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Exportar", Color.White, Color.Black, Modifier.weight(1f)) {
                save.launch("galvas-hub-backup-${LocalDate.now()}.json")
            }
            PillButton("Importar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) {
                open.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        }
        msg?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = Hub.Green, fontSize = 13.sp)
        }
    }
}

@Composable
fun PillButton(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(CircleShape).background(bg).border(1.dp, Color(0x1FFFFFFF), CircleShape)
            .clickable(onClick = onClick).padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

// ===================== Lembrete de hábitos =====================

@Composable
fun ReminderCard(vm: HubViewModel) {
    val ctx = LocalContext.current
    GlassCard(radius = 28.dp, glow = if (vm.reminderOn.value) Hub.Pink else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable {
                    TimePickerDialog(ctx, { _, h, m -> vm.setReminder(true, h, m) },
                        vm.reminderHour.value, vm.reminderMinute.value, true).show()
                },
            ) {
                Label("Lembrete diário")
                Text(
                    "%02d:%02d".format(vm.reminderHour.value, vm.reminderMinute.value),
                    color = if (vm.reminderOn.value) Hub.Text else Hub.Faint, fontSize = 34.sp, fontWeight = FontWeight.Light,
                )
                Text("Avisa se faltar algum hábito · toque para mudar", color = Hub.Muted, fontSize = 12.sp)
            }
            GlowToggle(vm.reminderOn.value, { vm.setReminder(it) }, Hub.Pink)
        }
    }
}


// ===================== Barra lateral =====================

@Composable
fun EdgeBarCard() {
    val ctx = LocalContext.current
    val store = remember { com.galvas.hub.data.Store(ctx) }
    var on by remember { mutableStateOf(store.getBool("edgeOn", true)) }
    var opacity by remember { mutableStateOf(store.getLong("edgeAlpha", 60).toInt()) }
    var serviceOn by remember { mutableStateOf(com.galvas.hub.system.AppVolume.isServiceOn(ctx)) }
    var wheel by remember { mutableStateOf(com.galvas.hub.system.Wheel.pkgs(store)) }
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { apps = loadApps(ctx) }
    LaunchedEffect(Unit) {
        while (true) { serviceOn = com.galvas.hub.system.AppVolume.isServiceOn(ctx); kotlinx.coroutines.delay(1500) }
    }
    fun saveWheel(list: List<String>) { wheel = list; com.galvas.hub.system.Wheel.save(store, list) }

    GlassCard(radius = 28.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Barra lateral")
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        !serviceOn -> "Ative em Acessibilidade para aparecer em cima dos outros apps"
                        on -> "Alcinha na borda direita · toque ou puxe"
                        else -> "Desligada"
                    },
                    color = Hub.Text, fontSize = 14.sp,
                )
            }
            if (serviceOn) GlowToggle(on, { on = it; store.putBool("edgeOn", it) })
        }
        if (!serviceOn) {
            Spacer(Modifier.height(12.dp))
            PillButton("Abrir Acessibilidade", Color.White, Color.Black) { com.galvas.hub.system.AppVolume.openSettings(ctx) }
        }

        // Transparência
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Transparência", modifier = Modifier.weight(1f))
            Text("${100 - opacity}%", color = Hub.Muted, fontFamily = Mono, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().height(26.dp)
                .pointerInput(Unit) {
                    fun set(x: Float) {
                        // arrastar para a direita = mais transparente
                        val t = (x / size.width).coerceIn(0f, 1f)
                        opacity = (100 - t * 80).toInt().coerceIn(20, 100)
                        store.putLong("edgeAlpha", opacity.toLong())
                    }
                    detectTapGestures { set(it.x) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { ch, _ ->
                        val t = (ch.position.x / size.width).coerceIn(0f, 1f)
                        opacity = (100 - t * 80).toInt().coerceIn(20, 100)
                        store.putLong("edgeAlpha", opacity.toLong())
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val t = (100 - opacity) / 80f
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(Color.Black, Color.White.copy(alpha = 0.15f))))
                .border(1.dp, Color(0x26FFFFFF), CircleShape))
            Box(Modifier.fillMaxWidth(t.coerceIn(0.04f, 1f)), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White))
            }
        }

        // Apps da roda
        Spacer(Modifier.height(16.dp))
        Label("Apps da roda (gire a barra para escolher)")
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(wheel.size) { i ->
                val pkg = wheel[i]
                val app = apps.firstOrNull { it.pkg == pkg }
                if (app != null || apps.isEmpty()) {
                    Box {
                        AppIcon(app?.icon)
                        Icon(
                            Icons.Rounded.Close, "Tirar", tint = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).size(18.dp).clip(CircleShape)
                                .background(Color(0xFF3A3A3C)).clickable { saveWheel(wheel - pkg) }.padding(3.dp),
                        )
                    }
                }
            }
            item {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF26262A))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp)).clickable { picking = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Add, "Adicionar app", tint = Color.White) }
            }
        }
    }

    if (picking) {
        AppPicker(
            apps = apps.filter { it.pkg !in wheel },
            onPick = { saveWheel(wheel + it.pkg); picking = false },
            onClose = { picking = false },
        )
    }
}


// ===================== Atualização (estilo loja) =====================

@Composable
fun UpdateCard() {
    val ctx = LocalContext.current
    val up = com.galvas.hub.system.Updater
    val rel = up.available
    GlassCard(radius = 28.dp, glow = if (rel != null) Hub.Green else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, null, tint = if (rel != null) Hub.Green else Hub.Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Label(if (rel != null) "Nova versão disponível" else "Versão ${up.currentName}", if (rel != null) Hub.Green else Hub.Muted)
                if (rel != null) {
                    Text(rel.name, color = Hub.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    if (rel.notes.isNotBlank()) Text(rel.notes.take(140), color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            up.downloading -> {
                Text("Baixando… ${(up.progress * 100).toInt()}%", color = Hub.Text, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Hub.Green.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxWidth(up.progress).fillMaxHeight().clip(CircleShape).background(Hub.Green))
                }
            }
            rel != null -> PillButton("Atualizar agora", Hub.Green, Color.Black) { up.downloadAndInstall(ctx) }
            else -> PillButton(if (up.checking) "Verificando…" else "Verificar atualização", Color(0xFF232325), Hub.Text) { up.check(manual = true) }
        }
        up.message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Hub.Yellow, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

// ===================== Galvas Hub no notebook =====================

@Composable
fun NotebookCard() {
    val ctx = LocalContext.current
    val link = com.galvas.hub.system.DesktopLink
    var on by remember { mutableStateOf(link.enabled(ctx)) }
    GlassCard(radius = 28.dp, glow = if (on && link.running) Hub.Orange else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Laptop, null, tint = if (on) Hub.Orange else Hub.Muted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Label("Notebook")
                Text(
                    when {
                        !on -> "Desligado"
                        link.clients > 0 -> "Aberto no notebook · ${link.lastVia ?: ""}"
                        else -> "Esperando o notebook (cabo ou Wi-Fi)"
                    },
                    color = Hub.Text, fontSize = 14.sp,
                )
            }
            GlowToggle(on, { on = it; link.setEnabled(ctx, it) })
        }
        if (on) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Label("PIN (Wi-Fi)")
                    Text(link.pin(ctx).chunked(3).joinToString(" "), color = Color.White, fontSize = 26.sp, fontFamily = Mono)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Label("Endereço")
                    Text(link.address ?: "sem Wi-Fi", color = Hub.Muted, fontSize = 12.sp, fontFamily = Mono)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "No notebook, rode uma vez o Instalar.bat da pasta \"notebook\" do projeto. Depois é só conectar.",
                color = Hub.Faint, fontSize = 12.sp, lineHeight = 16.sp,
            )
            Spacer(Modifier.height(12.dp))
            NotebookExtras()
        }
    }
}

/** Ligar o notebook pela rede e escolher o papel de parede da página do Hub no notebook. */
@Composable
private fun NotebookExtras() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val wake = com.galvas.hub.system.WakePc
    var msg by remember { mutableStateOf<String?>(null) }
    var hasWall by remember { mutableStateOf(wake.hasWallpaper(ctx)) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) scope.launch {
            hasWall = wake.setWallpaper(ctx, uri)
            msg = if (hasWall) "Pronto! Em alguns segundos vira o papel de parede do notebook (com o notebook conectado ao Hub)." else "Não consegui usar essa imagem."
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton("Ligar notebook", Color.White, Color.Black, Modifier.weight(1f)) {
            if (wake.macs(ctx).isEmpty()) { msg = "Conecte o notebook ao Hub uma vez (cabo ou Wi-Fi) para o celular aprender o endereço dele."; return@PillButton }
            scope.launch {
                msg = if (wake.wake(ctx)) "Sinal enviado para o ${wake.name(ctx)}. Se ele estiver em suspensão na mesma rede, liga em alguns segundos."
                else "Não consegui enviar. O celular está no Wi-Fi de casa?"
            }
        }
        PillButton(if (hasWall) "Trocar fundo" else "Fundo do notebook", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) {
            pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
    if (hasWall) Text("Tirar papel de parede", color = Hub.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp).clickable {
        scope.launch { wake.setWallpaper(ctx, null); hasWall = false }
    })
    msg?.let { Text(it, color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp)) }
}


/** Botão "Tédio": chama um bicho aleatório do jogo do labirinto, que fica andando por cima de qualquer app. */
@Composable
fun TedioCard() {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableIntStateOf(com.galvas.hub.system.Pets.count()) }
    GlassCard(radius = 28.dp, padding = 16.dp, glow = Hub.Purple) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Hub.Purple.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SportsEsports, null, tint = Hub.Purple)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Tédio", color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(msg ?: "Um bicho do labirinto aparece e passeia na sua tela", color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(if (count == 0) "Tédio!" else "Mais um", Hub.Purple, Color.White, Modifier.weight(1f)) {
                msg = com.galvas.hub.system.Pets.spawn(ctx); count = com.galvas.hub.system.Pets.count()
            }
            if (count > 0) PillButton("Mandar embora", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) {
                com.galvas.hub.system.Pets.clear(); count = 0; msg = null
            }
        }
        if (count > 0) {
            Spacer(Modifier.height(8.dp))
            Text("Toque nele para brincar, toque duas vezes, arraste para carregar ou segure para ele ir embora.",
                color = Hub.Faint, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}
