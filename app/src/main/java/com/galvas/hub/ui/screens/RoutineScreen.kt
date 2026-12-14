package com.galvas.hub.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.AssistActivity
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.data.Store
import com.galvas.hub.system.Backup
import com.galvas.hub.system.Briefing
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Resumo da manhã (falado ao desbloquear) e backup automático. */
@Composable
fun RoutineScreen(vm: HubViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val scope = rememberCoroutineScope()
    var briefOn by remember { mutableStateOf(Briefing.enabled(store)) }
    var from by remember { mutableIntStateOf(Briefing.startHour(store)) }
    var to by remember { mutableIntStateOf(Briefing.endHour(store)) }
    var last by remember { mutableLongStateOf(Backup.lastOk(store)) }
    var msg by remember { mutableStateOf(Backup.lastMsg(store)) }
    var busy by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    var hasToken by remember { mutableStateOf(Backup.ghToken(store).isNotBlank()) }
    var repo by remember { mutableStateOf(Backup.ghRepo(store)) }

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
                    Label("Rotina")
                    Text("Resumo e backup", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
            }
        }

        // ---------- Resumo da manhã ----------
        item {
            GlassCard(radius = 28.dp, padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Resumo da manhã", color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Na primeira vez que você desbloqueia o celular de manhã, o personagem aparece e fala clima, agenda, tarefas, sequência e gastos.",
                            color = Hub.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    GlowToggle(briefOn, { briefOn = it; store.putBool("briefOn", it) })
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Entre", color = Hub.Muted, fontSize = 13.sp)
                    Spacer(Modifier.width(8.dp))
                    HourPicker(from, 3..10) { from = it; store.putLong("briefFrom", it.toLong()) }
                    Spacer(Modifier.width(8.dp))
                    Text("e", color = Hub.Muted, fontSize = 13.sp)
                    Spacer(Modifier.width(8.dp))
                    HourPicker(to, (from + 1)..14) { to = it; store.putLong("briefTo", it.toLong()) }
                }
                Spacer(Modifier.height(14.dp))
                PillButton("Ouvir o resumo agora", Color.White, Color.Black, Modifier.fillMaxWidth()) {
                    ctx.startActivity(Intent(ctx, AssistActivity::class.java).putExtra("briefing", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Spacer(Modifier.height(8.dp))
                Text("Precisa do serviço de Acessibilidade do Galvas Hub ligado (o mesmo da barra lateral). Também dá para pedir: \"resumo do dia\".",
                    color = Hub.Faint, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }

        // ---------- Backup ----------
        item {
            GlassCard(radius = 28.dp, padding = 18.dp) {
                Text("Backup automático", color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("Todo dia de madrugada o app salva uma cópia de tudo (tarefas, hábitos, humor, cofre, gastos, macros e ajustes) em Downloads/GalvasHub. " +
                    "Senhas e chaves não vão junto.", color = Hub.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    if (last == 0L) "Ainda não fez nenhum backup."
                    else "Último backup: " + Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM 'às' HH:mm")),
                    color = Hub.Text, fontSize = 14.sp,
                )
                if (msg.isNotBlank()) Text(msg, color = Hub.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                PillButton(if (busy) "Salvando…" else "Fazer backup agora", Color.White, Color.Black, Modifier.fillMaxWidth()) {
                    if (busy) return@PillButton
                    busy = true
                    scope.launch {
                        msg = withContext(Dispatchers.IO) { Backup.runNow(ctx) }
                        last = Backup.lastOk(store); busy = false
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Para voltar um backup (ex.: celular novo): card Backup da tela inicial > Importar, e escolha o arquivo galvas-hub-backup.json.",
                    color = Hub.Faint, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }

        // ---------- Backup no GitHub (opcional) ----------
        item {
            GlassCard(radius = 28.dp, padding = 18.dp) {
                Text("Cópia também no GitHub (opcional)", color = Hub.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Assim o backup fica fora do celular. Crie um repositório PRIVADO chamado \"$repo\" e um token que só pode escrever nele.",
                    color = Hub.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(10.dp))
                PillButton("1. Criar repositório privado", Color(0xFF232325), Hub.Text, Modifier.fillMaxWidth()) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/new?name=$repo&visibility=private")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Spacer(Modifier.height(8.dp))
                PillButton("2. Criar token (Contents: leitura e escrita)", Color(0xFF232325), Hub.Text, Modifier.fillMaxWidth()) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/personal-access-tokens/new")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Spacer(Modifier.height(10.dp))
                if (hasToken) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✓ Token salvo", color = Hub.Green, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("tirar", color = Hub.Muted, fontSize = 13.sp, modifier = Modifier.clip(CircleShape)
                            .clickable { store.putString("bkGhToken", ""); hasToken = false }.padding(6.dp))
                    }
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        if (token.isEmpty()) Text("3. Cole o token aqui", color = Hub.Faint, fontSize = 13.sp)
                        BasicTextField(token, { token = it.trim() }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                            textStyle = TextStyle(color = Hub.Text, fontSize = 13.sp), cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.width(8.dp))
                    PillButton("Salvar", Color.White, Color.Black) {
                        if (token.length > 10) { store.putString("bkGhToken", token); token = ""; hasToken = true }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("O token fica só no celular e nunca entra no backup.", color = Hub.Faint, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun HourPicker(value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.clip(CircleShape).background(Color(0xFF1C1C1E)), verticalAlignment = Alignment.CenterVertically) {
        Text("−", color = Hub.Text, fontSize = 18.sp, modifier = Modifier.clip(CircleShape)
            .clickable { if (value > range.first) onChange(value - 1) }.padding(horizontal = 14.dp, vertical = 6.dp))
        Text("${value}h", color = Hub.Text, fontSize = 15.sp)
        Text("+", color = Hub.Text, fontSize = 18.sp, modifier = Modifier.clip(CircleShape)
            .clickable { if (value < range.last) onChange(value + 1) }.padding(horizontal = 14.dp, vertical = 6.dp))
    }
}
