package com.galvas.hub.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.system.BatteryInfo
import com.galvas.hub.system.MediaHub
import com.galvas.hub.system.MediaState
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import com.galvas.hub.ui.theme.OWNER
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PT = Locale("pt", "BR")

@Composable
fun HomeScreen(vm: HubViewModel, battery: BatteryInfo, media: MediaState, go: (Int) -> Unit) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(1000) } }
    LaunchedEffect(Unit) { vm.refreshWeather(); vm.refreshAgenda() }
    val calPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshAgenda() }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Cabeçalho: data + relógio (números no estilo do relógio da tela de bloqueio)
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(
                        now.format(DateTimeFormatter.ofPattern("EEE d MMM", PT)).replace(".", "").uppercase(),
                        color = Hub.Text.copy(alpha = 0.9f), fontSize = 14.sp, fontFamily = Mono, letterSpacing = 2.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(10.dp))
                    LockClock(now)
                }
                Text(
                    "Olá,\n$OWNER", color = Hub.Text.copy(alpha = 0.85f), fontSize = 16.sp, lineHeight = 20.sp,
                    modifier = Modifier.padding(bottom = 22.dp),
                )
            }
        }

        // Versão nova? aparece logo no topo
        if (com.galvas.hub.system.Updater.available != null) item { UpdateCard() }

        // Clima
        item { WeatherCard(vm) }

        // Navegação (sem Google Maps)
        item { NavHomeCard(vm) { go(com.galvas.hub.Tabs.NAV) } }

        // Linha 1: temperatura da bateria + anéis
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BatteryDial(battery, Modifier.weight(1f))
                RingsCard(vm, battery, Modifier.weight(1f))
            }
        }

        // Sequência + passos
        item { StreakCard(vm, onClick = { go(3) }) }

        // Agenda e despertador
        item { AgendaCard(vm) { calPerm.launch(Manifest.permission.READ_CALENDAR) } }
        item { AlarmCard(vm) }

        // Galeria
        item { GalleryCard { go(com.galvas.hub.Tabs.GALLERY) } }

        // Tocando agora
        item { MiniPlayer(media, now) { go(1) } }

        // Resumo estilo navegação
        item { SummaryCard(vm) { go(2) } }

        // Galvas Hub no notebook
        item { NotebookCard() }

        // Barra lateral (por cima de qualquer app)
        item { EdgeBarCard() }

        // Backup
        item { BackupCard(vm) }

        // Versão do app / verificar atualização
        if (com.galvas.hub.system.Updater.available == null) item { UpdateCard() }

        // Tela sempre ligada
        item {
            GlassCard(radius = 28.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label("Tela sempre ligada")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (vm.keepScreenOn.value) "A tela não vai apagar" else "Desligado",
                            color = Hub.Text, fontSize = 15.sp,
                        )
                    }
                    GlowToggle(vm.keepScreenOn.value, { vm.setKeepScreenOn(it) })
                }
            }
        }
    }
}

// Mostrador estilo "38°" — temperatura da bateria
@Composable
private fun BatteryDial(b: BatteryInfo, modifier: Modifier) {
    val hot = when {
        b.tempC >= 40 -> Hub.Pink
        b.tempC >= 34 -> Hub.Orange
        else -> Hub.Yellow
    }
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(38.dp))
            .background(Color(0xFF0A0A0B))
            .drawBehind {
                // brilho quente na base
                val c = Offset(size.width / 2, size.height * 1.05f)
                drawCircle(Brush.radialGradient(listOf(hot.copy(alpha = 0.95f), hot.copy(alpha = 0.25f), Color.Transparent), c, size.width * 0.75f), size.width * 0.75f, c)
            }
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x33FFFFFF), hot.copy(alpha = 0.5f))), RoundedCornerShape(38.dp)),
    ) {
        // marcações do mostrador
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val cx = size.width / 2
            val ticks = 40
            for (i in 0..ticks) {
                val ang = -120f + 240f * i / ticks
                rotate(ang, Offset(cx, size.height * 0.62f)) {
                    drawLine(
                        Color.White.copy(alpha = if (i % 5 == 0) 0.45f else 0.18f),
                        Offset(cx, size.height * 0.08f), Offset(cx, size.height * 0.08f + if (i % 5 == 0) 9f else 5f),
                        strokeWidth = 2f,
                    )
                }
            }
            val frac = ((b.tempC - 20f) / 30f).coerceIn(0f, 1f)
            rotate(-120f + 240f * frac, Offset(cx, size.height * 0.62f)) {
                drawLine(Color.White, Offset(cx, size.height * 0.06f), Offset(cx, size.height * 0.30f), strokeWidth = 3f, cap = StrokeCap.Round)
            }
        }
        Column(Modifier.align(Alignment.Center).padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Bateria", color = Hub.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            Row(verticalAlignment = Alignment.Top) {
                Text("%.0f".format(b.tempC), color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Light, letterSpacing = (-3).sp)
                Text("°", color = Color.White, fontSize = 22.sp)
            }
            Text(
                "${b.level}%" + if (b.charging) " ⚡" else "",
                color = Color.White.copy(alpha = 0.85f), fontFamily = Mono, fontSize = 12.sp,
            )
        }
    }
}

// Três anéis: bateria, tarefas, hábitos de hoje
@Composable
private fun RingsCard(vm: HubViewModel, b: BatteryInfo, modifier: Modifier) {
    val tasksPct = if (vm.tasks.isEmpty()) 0f else vm.tasks.count { it.done } / vm.tasks.size.toFloat()
    val today = vm.today()
    val habitsPct = if (vm.habits.isEmpty()) 0f else vm.habits.count { it.doneOn(today) } / vm.habits.size.toFloat()
    GlassCard(modifier.aspectRatio(1f), radius = 38.dp, padding = 14.dp) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
            RingRow(Icons.Rounded.BatteryChargingFull, b.level / 100f, Hub.Orange, "${b.level}%")
            RingRow(Icons.Rounded.Checklist, tasksPct, Hub.Green, "${(tasksPct * 100).toInt()}%")
            RingRow(Icons.Rounded.LocalFireDepartment, habitsPct, Hub.Yellow, "${(habitsPct * 100).toInt()}%")
        }
    }
}

@Composable
private fun RingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, p: Float, c: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Ring(p, c, 40.dp, 4.dp) { Icon(icon, null, tint = Hub.Text, modifier = Modifier.size(17.dp)) }
        Spacer(Modifier.width(12.dp))
        Text(label, color = Hub.Text, fontSize = 15.sp, fontFamily = Mono)
    }
}

// Sequência de dias + passos
@Composable
fun StreakCard(vm: HubViewModel, onClick: (() -> Unit)? = null) {
    val today = vm.today()
    val dow = LocalDate.now().dayOfWeek.value // 1 = segunda
    val monday = today - (dow - 1)
    val names = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
    val steps = vm.steps.steps.intValue
    val pct = (steps / vm.stepGoal.toFloat()).coerceIn(0f, 1f)

    GlassCard(radius = 34.dp, glow = Hub.Pink, padding = 22.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // pet da sequência (imagem 3): o fogo cresce com os dias seguidos
            com.galvas.hub.ui.face.StreakPet(Modifier.size(width = 64.dp, height = 78.dp), vm.bestStreak())
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Label("Sequência", Hub.Muted)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${vm.bestStreak()}", color = Hub.Text, fontSize = 30.sp, fontFamily = Mono)
                    Text("  DIAS", color = Hub.Text, fontSize = 15.sp, fontFamily = Mono, modifier = Modifier.padding(bottom = 5.dp))
                }
            }
            Icon(Icons.Rounded.DirectionsWalk, null, tint = Hub.Muted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (i in 0..6) {
                val day = monday + i
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        vm.anyHabitOn(day) -> Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Hub.Green),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(20.dp)) }
                        day == today -> Ring(0.7f, Hub.Green, 34.dp, 2.dp)
                        else -> Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF2A2A2C)))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(names[i], color = if (day == today) Hub.Text else Hub.Muted, fontFamily = Mono, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Label("Passos", Hub.Muted)
        Spacer(Modifier.height(6.dp))
        if (!vm.steps.available.value) {
            Text("Sensor de passos indisponível", color = Hub.Muted, fontSize = 15.sp)
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$steps", color = Hub.Text, fontSize = 38.sp, fontWeight = FontWeight.Light)
                Text("/%,d".format(vm.stepGoal).replace(',', '.'), color = Hub.Muted, fontFamily = Mono, fontSize = 15.sp, modifier = Modifier.padding(bottom = 7.dp))
                Spacer(Modifier.weight(1f))
                Text("${(pct * 100).toInt()}%", color = Hub.Muted, fontFamily = Mono, fontSize = 15.sp, modifier = Modifier.padding(bottom = 7.dp))
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(Hub.Green.copy(alpha = 0.15f))) {
                Box(Modifier.fillMaxWidth(pct).fillMaxHeight().clip(CircleShape).background(Hub.Green))
            }
        }
    }
}

// Mini player estilo widget do Spotify (aba verde com a hora)
@Composable
private fun MiniPlayer(media: MediaState, now: LocalDateTime, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val np = media.now
    Box {
        // aba verde
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = 18.dp)
                .drawBehind {
                    drawCircle(Brush.radialGradient(listOf(Hub.Green.copy(alpha = 0.5f), Color.Transparent)), size.width * 0.8f)
                }
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(Hub.Green)
                .padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 26.dp),
        ) {
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        GlassCard(Modifier.padding(top = 34.dp), radius = 30.dp, onClick = onClick) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF222224)), contentAlignment = Alignment.Center) {
                    if (np?.art != null) {
                        Image(np.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Rounded.MusicNote, null, tint = Hub.Green)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Label(if (np?.playing == true) "• Tocando agora" else "• Música", Hub.Green)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        np?.title?.ifBlank { null } ?: if (media.access) "Nada tocando" else "Toque para configurar",
                        color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (!np?.artist.isNullOrBlank()) {
                        Text(np!!.artist, color = Hub.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(Hub.Green).clickable { MediaHub.togglePlay(ctx) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Tocar/pausar", tint = Color.Black)
                }
            }
            if (np != null && np.durationMs > 0) {
                Spacer(Modifier.height(14.dp))
                ProgressLine(np.positionMs / np.durationMs.toFloat(), Hub.Green)
            }
        }
    }
}

@Composable
fun ProgressLine(p: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color(0xFF2E2E30)))
        Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).height(3.dp).clip(CircleShape).background(color))
        Box(Modifier.fillMaxWidth(p.coerceIn(0.02f, 1f)), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        }
    }
}

// Resumo no estilo do widget de navegação (número grande + painel lateral)
@Composable
private fun SummaryCard(vm: HubViewModel, onClick: () -> Unit) {
    val pending = vm.tasks.count { !it.done }
    val next = vm.tasks.firstOrNull { !it.done }?.text
    Row(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(Color(0xFF0F0F10))
            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(36.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Column(Modifier.weight(1.2f).fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text("$pending", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp)
            Text(if (pending == 1) "tarefa pendente" else "tarefas pendentes", color = Hub.Muted, fontSize = 14.sp)
            Box(
                Modifier.clip(RoundedCornerShape(10.dp)).background(Hub.Green).border(2.dp, Color.White, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(next ?: "Tudo feito", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(Color(0xFF2A2A2C)).padding(14.dp),
        ) {
            // barrinha de progresso vertical
            val done = if (vm.tasks.isEmpty()) 0f else vm.tasks.count { it.done } / vm.tasks.size.toFloat()
            Box(Modifier.width(6.dp).fillMaxHeight().clip(CircleShape).background(Color(0xFF444446))) {
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight(done).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Hub.Green, Hub.Orange))),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Stat("${vm.notes.size}", "notas")
                Stat("${vm.habits.size}", "hábitos")
                Stat("${vm.tasks.count { it.done }}", "feitas")
            }
        }
    }
}

@Composable
private fun Stat(n: String, label: String) {
    Column {
        Text(n, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
        Text(label, color = Hub.Muted, fontSize = 12.sp, lineHeight = 13.sp)
    }
}


@Composable
private fun LockClock(now: LocalDateTime) {
    // Desenho dos números do relógio da tela de bloqueio: fonte serifada grossa (Gravitas One),
    // hora em cima e minutos embaixo, bem juntinhos (o espaço é cortado na medida do número).
    val serif = remember { androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.galvas.hub.R.font.gravitas_one)) }
    val em = 112.dp                 // tamanho da fonte
    val digitH = em * 0.73f         // altura real dos números nessa fonte
    val topCut = em * 0.235f        // espaço vazio que a fonte põe em cima dos números
    val style = androidx.compose.ui.text.TextStyle(
        color = Hub.Text, fontFamily = serif,
        fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { em.toSp() },
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
        letterSpacing = (-1).sp,
    )
    Column(verticalArrangement = Arrangement.spacedBy(em * 0.13f)) {
        listOf("HH", "mm").forEach { p ->
            Box(Modifier.height(digitH)) {
                Text(
                    now.format(DateTimeFormatter.ofPattern(p)), style = style, maxLines = 1, softWrap = false,
                    modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true).offset(y = -topCut),
                )
            }
        }
    }
}
