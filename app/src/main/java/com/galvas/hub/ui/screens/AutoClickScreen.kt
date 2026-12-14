package com.galvas.hub.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.galvas.hub.system.AppVolume
import com.galvas.hub.system.AutoClick
import com.galvas.hub.system.Macro
import com.galvas.hub.system.MacroStep
import com.galvas.hub.system.Macros
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono

@Composable
fun AutoClickScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var serviceOn by remember { mutableStateOf(AutoClick.available()) }
    LifecycleResumeEffect(Unit) { serviceOn = AutoClick.available(); onPauseOrDispose { } }

    var interval by remember { mutableStateOf(200f) }   // ms
    var count by remember { mutableStateOf("0") }       // 0 = sem limite
    var targetOn by remember { mutableStateOf(false) }
    var macros by remember { mutableStateOf(Macros.load(ctx)) }
    var editing by remember { mutableStateOf<Macro?>(null) }
    val running by AutoClick.running
    val status by AutoClick.status

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
                Spacer(Modifier.width(14.dp))
                Column {
                    Label("Toques automáticos")
                    Text("Auto clique", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
            }
        }
        if (!serviceOn) item {
            GlassCard(radius = 26.dp, padding = 16.dp) {
                Text("Precisa ligar o serviço do Galvas Hub", color = Hub.Text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("Em Acessibilidade > Apps instalados > Galvas Hub, ligue a chave. É o mesmo serviço do volume por app e da barra lateral.",
                    color = Hub.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(10.dp))
                PillButton("Abrir acessibilidade", Color.White, Color.Black) { AppVolume.openSettings(ctx) }
            }
        }
        if (running) item {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Hub.Green.copy(alpha = 0.15f)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Hub.Green))
                Spacer(Modifier.width(10.dp))
                Text(status.ifBlank { "Rodando…" }, color = Hub.Text, modifier = Modifier.weight(1f))
                PillButton("Parar", Color.White, Color.Black) { AutoClick.stop() }
            }
        }

        // ----- Clicador simples -----
        item {
            GlassCard(radius = 28.dp, padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AdsClick, null, tint = Hub.Blue)
                    Spacer(Modifier.width(10.dp))
                    Text("Clicar sem parar", color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                Text("1. Mostre a mira e arraste até onde quer clicar.  2. Toque em Começar.  3. Use o botão Parar no topo da tela.",
                    color = Hub.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Intervalo", color = Hub.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(if (interval < 1000) "${interval.toInt()} ms" else "${"%.1f".format(interval / 1000)} s", color = Hub.Text, fontFamily = Mono)
                }
                Slider(interval, { interval = it }, valueRange = 30f..5000f,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Hub.Blue, inactiveTrackColor = Color(0xFF2A2A2C)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Quantos cliques (0 = sem limite)", color = Hub.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    NumberBox(count, { count = it.filter(Char::isDigit).take(6) }, Modifier.width(90.dp))
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(if (targetOn) "Esconder mira" else "Mostrar mira", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) {
                        if (!serviceOn) { AppVolume.openSettings(ctx); return@PillButton }
                        if (targetOn) AutoClick.hideTarget() else AutoClick.showTarget(ctx)
                        targetOn = !targetOn
                    }
                    PillButton("Começar", Color.White, Color.Black, Modifier.weight(1f)) {
                        if (!serviceOn) { AppVolume.openSettings(ctx); return@PillButton }
                        if (!targetOn) { AutoClick.showTarget(ctx); targetOn = true }
                        AutoClick.startClicking(interval.toLong(), count.toIntOrNull() ?: 0)
                    }
                }
            }
        }

        // ----- Macros -----
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("Macros", Hub.Text, Modifier.weight(1f))
                Text("+ Nova", color = Hub.Text, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).clickable {
                    editing = Macro(System.currentTimeMillis(), "Minha macro", emptyList())
                }.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
        if (macros.isEmpty()) item { Empty("Macro é uma sequência de passos: abrir um app, esperar, tocar, arrastar, voltar… Crie uma em + Nova.") }
        items(macros.size) { i ->
            val m = macros[i]
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF121214)).clickable { editing = m }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.name, color = Hub.Text, fontWeight = FontWeight.SemiBold)
                    Text("${m.steps.size} passos" + when (m.repeat) { 1 -> ""; 0 -> " · repete sem parar"; else -> " · repete ${m.repeat}x" },
                        color = Hub.Muted, fontSize = 12.sp)
                }
                Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White).clickable {
                    if (!serviceOn) AppVolume.openSettings(ctx) else AutoClick.runMacro(ctx, m)
                }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PlayArrow, "Rodar", tint = Color.Black) }
            }
        }
        item {
            Text("Dica: alguns jogos e apps de banco bloqueiam toques automáticos. Não use para trapacear em jogos online, pode dar banimento.",
                color = Hub.Faint, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }

    editing?.let { m ->
        MacroEditor(m, onSave = { nm ->
            macros = macros.filter { it.id != nm.id } + nm; Macros.save(ctx, macros); editing = null
        }, onDelete = {
            macros = macros.filter { it.id != m.id }; Macros.save(ctx, macros); editing = null
        }, onClose = { editing = null })
    }
}

@Composable
private fun NumberBox(v: String, on: (String) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        BasicTextField(v, on, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = TextStyle(color = Hub.Text, fontFamily = Mono), cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun MacroEditor(start: Macro, onSave: (Macro) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(start.name) }
    var repeat by remember { mutableStateOf(start.repeat.toString()) }
    var steps by remember { mutableStateOf(start.steps) }
    var adding by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    LaunchedEffect(picking) { if (picking && apps.isEmpty()) apps = loadApps(ctx) }

    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).clip(RoundedCornerShape(30.dp)).background(Color(0xFF121213)).padding(18.dp)) {
            Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                BasicTextField(name, { name = it }, singleLine = true, textStyle = TextStyle(color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                    cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Repetir (0 = sem parar)", color = Hub.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                NumberBox(repeat, { repeat = it.filter(Char::isDigit).take(4) }, Modifier.width(80.dp))
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (steps.isEmpty()) Text("Nenhum passo ainda. Adicione abaixo.", color = Hub.Faint, fontSize = 13.sp)
                steps.forEachIndexed { i, st ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C1C1E)).padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = Hub.Faint, fontFamily = Mono, fontSize = 12.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(st.describe(), color = Hub.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (i > 0) Icon(Icons.Rounded.KeyboardArrowUp, "Subir", tint = Hub.Muted, modifier = Modifier.size(36.dp).clickable {
                            steps = steps.toMutableList().apply { add(i - 1, removeAt(i)) } }.padding(8.dp))
                        Icon(Icons.Rounded.Close, "Tirar", tint = Hub.Muted, modifier = Modifier.size(36.dp).clickable {
                            steps = steps.filterIndexed { k, _ -> k != i } }.padding(8.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Label("Adicionar passo")
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "tap" to "Toque na mira", "swipe" to "Arrastar", "wait" to "Esperar", "app" to "Abrir app",
                    "back" to "Voltar", "home" to "Início", "recents" to "Recentes", "notifications" to "Notificações",
                ).forEach { (t, label) ->
                    Text(label, color = Hub.Text, fontSize = 13.sp, modifier = Modifier.clip(CircleShape).border(1.dp, Color(0xFF333336), CircleShape)
                        .clickable {
                            when (t) {
                                "tap" -> {
                                    val p = AutoClick.targetPos()
                                    if (p == null) { AutoClick.showTarget(ctx); android.widget.Toast.makeText(ctx, "Arraste a mira até o lugar e toque de novo", android.widget.Toast.LENGTH_LONG).show() }
                                    else steps = steps + MacroStep("tap", p.x, p.y)
                                }
                                "swipe", "wait" -> adding = t
                                "app" -> picking = true
                                else -> steps = steps + MacroStep(t)
                            }
                        }.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Apagar", Color(0xFF232325), Hub.Pink, Modifier.weight(1f)) { AutoClick.hideTarget(); onDelete() }
                PillButton("Salvar", Color.White, Color.Black, Modifier.weight(1f)) {
                    AutoClick.hideTarget()
                    onSave(start.copy(name = name.ifBlank { "Macro" }, steps = steps, repeat = repeat.toIntOrNull() ?: 1))
                }
            }
        }
    }

    adding?.let { t ->
        StepValueDialog(t, onDone = { st -> steps = steps + st; adding = null }) { adding = null }
    }
    if (picking) AppPicker(apps = apps, onPick = { steps = steps + MacroStep("app", pkg = it.pkg, label = it.label); picking = false }, onClose = { picking = false })
}

@Composable
private fun Modifier.verticalScroll(rememberScrollState()): Modifier = this.then(Modifier.verticalScroll(rememberScrollState()))

@Composable
private fun StepValueDialog(type: String, onDone: (MacroStep) -> Unit, onClose: () -> Unit) {
    val dm = LocalContext.current.resources.displayMetrics
    var secs by remember { mutableStateOf("1") }
    var dir by remember { mutableStateOf("up") }
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color(0xFF121213)).padding(20.dp)) {
            if (type == "wait") {
                Text("Esperar quantos segundos?", color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                NumberBox(secs, { secs = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(5) })
            } else {
                Text("Arrastar para onde?", color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("up" to "Cima", "down" to "Baixo", "left" to "Esquerda", "right" to "Direita").forEach { (k, l) ->
                        Text(l, color = if (dir == k) Color.Black else Hub.Text, fontSize = 13.sp, modifier = Modifier.clip(CircleShape)
                            .background(if (dir == k) Color.White else Color(0xFF232325)).clickable { dir = k }.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Começa no meio da tela (ex.: rolar o feed).", color = Hub.Faint, fontSize = 12.sp)
            }
            Spacer(Modifier.height(16.dp))
            PillButton("Adicionar", Color.White, Color.Black, Modifier.fillMaxWidth()) {
                if (type == "wait") onDone(MacroStep("wait", ms = ((secs.replace(',', '.').toDoubleOrNull() ?: 1.0) * 1000).toLong()))
                else {
                    val cx = dm.widthPixels / 2f; val cy = dm.heightPixels / 2f
                    val dx = dm.widthPixels * 0.35f; val dy = dm.heightPixels * 0.3f
                    val (x2, y2) = when (dir) { "up" -> cx to cy - dy; "down" -> cx to cy + dy; "left" -> cx - dx to cy; else -> cx + dx to cy }
                    onDone(MacroStep("swipe", cx, cy, x2, y2, ms = 350))
                }
            }
        }
    }
}
