package com.galvas.hub.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.Store
import com.galvas.hub.system.Challenges
import com.galvas.hub.system.GameBreak
import com.galvas.hub.voice.Ai
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Desafios: configurar quando, quantos, nível e tipos; e fazer o desafio do momento. */
@Composable
fun ChallengeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember { Store(ctx) }
    var rev by remember { mutableIntStateOf(0) }
    fun save(block: () -> Unit) { block(); Challenges.schedule(ctx); rev++ }
    val on = remember(rev) { Challenges.on(s) }
    val vacation = remember(rev) { Challenges.vacation(s) }
    val perDay = remember(rev) { Challenges.perDay(s) }
    val level = remember(rev) { Challenges.level(s) }
    val from = remember(rev) { Challenges.from(s) }
    val to = remember(rev) { Challenges.to(s) }
    val onlyHome = remember(rev) { Challenges.onlyHome(s) }
    val types = remember(rev) { Challenges.types(s) }
    val hasHome = remember(rev) { Challenges.hasHome(s) }
    val cur = remember(rev) { Challenges.current(ctx) }
    var msg by remember { mutableStateOf<String?>(null) }

    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        msg = if (Challenges.saveHome(ctx)) "Casa salva! Agora os desafios só chegam quando você estiver aqui." else
            "Não achei sua localização agora. Ligue a localização do celular e tente de novo."
        rev++
    }

    // Caça ao tesouro: tira a foto e a IA confere se achou as coisas certas
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    val gbOn = remember(rev) { GameBreak.on(s) }
    val gbMin = remember(rev) { GameBreak.minutes(s) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        val goal = cur?.optString("text")?.substringAfter(": ") ?: return@rememberLauncherForActivityResult
        if (bmp == null) return@rememberLauncherForActivityResult
        checking = true; msg = "Conferindo a foto…"
        scope.launch {
            val b64 = withContext(Dispatchers.Default) {
                val out = java.io.ByteArrayOutputStream(); bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
                android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
            }
            val sys = "Você é o juiz de uma caça ao tesouro em casa. Responda em português, começando com SIM ou NAO, e depois uma frase curta e divertida."
            val (a, err) = Ai.generate(s, sys, JSONArray().put(Ai.filePart("image/jpeg", b64))
                .put(Ai.textPart("O desafio era achar e fotografar: $goal. A foto mostra isso?")), maxTokens = 120, temp = 0.6)
            checking = false
            when {
                a == null -> { Challenges.done(ctx); msg = "Não deu para a IA conferir ($err). Contei mesmo assim 😉" }
                a.trim().uppercase().startsWith("SIM") -> { Challenges.done(ctx); msg = "✓ " + a.trim().drop(3).trimStart(',', '.', '!', ' ') }
                else -> msg = "Ainda não: " + a.trim().removePrefix("NAO").removePrefix("NÃO").trimStart(',', '.', '!', ' ')
            }
            rev++
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Label("Pra não ficar parado")
                    Text("Desafios", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
                GlowToggle(on, { v -> save { s.putBool("chOn", v) } })
            }
        }

        // ---------- desafio do momento ----------
        item {
            GlassCard(radius = 30.dp, padding = 18.dp, glow = Hub.Orange) {
                if (cur != null) {
                    Text(cur.optString("emoji") + "  Desafio de agora", color = Hub.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(cur.optString("text"), color = Hub.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (Challenges.isHunt(cur)) PillButton(if (checking) "Conferindo…" else "Tirar foto 📷", Color.White, Color.Black, Modifier.weight(1f)) {
                            if (!checking) photo.launch(null)
                        } else PillButton("Feito ✓", Color.White, Color.Black, Modifier.weight(1f)) { Challenges.done(ctx); msg = "Boa! Contou na sua sequência 🔥"; rev++ }
                        PillButton("Trocar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { Challenges.now(ctx); rev++ }
                    }
                } else {
                    Text("Nenhum desafio agora", color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("Hoje: ${Challenges.todayDone(ctx)} feito(s) · Total: ${Challenges.totalDone(ctx)}", color = Hub.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    PillButton("Me dá um desafio agora", Color.White, Color.Black, Modifier.fillMaxWidth()) { Challenges.now(ctx); rev++ }
                }
                msg?.let { Spacer(Modifier.height(8.dp)); Text(it, color = if (it.startsWith("Ainda")) Hub.Orange else Hub.Green, fontSize = 13.sp) }
            }
        }

        // ---------- quando ----------
        item {
            GlassCard(radius = 26.dp, padding = 16.dp) {
                Label("Quando", Hub.Text)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Opt("Só fim de semana", !vacation, Modifier.weight(1f)) { save { s.putBool("chVacation", false) } }
                    Opt("Todo dia (férias)", vacation, Modifier.weight(1f)) { save { s.putBool("chVacation", true) } }
                }
                Spacer(Modifier.height(14.dp))
                Stepper("Vezes por dia", "$perDay", { if (perDay > 1) save { s.putLong("chPerDay", (perDay - 1).toLong()) } },
                    { if (perDay < 8) save { s.putLong("chPerDay", (perDay + 1).toLong()) } })
                Stepper("Começa às", "${from}h", { if (from > 5) save { s.putLong("chFrom", (from - 1).toLong()) } },
                    { if (from < to - 1) save { s.putLong("chFrom", (from + 1).toLong()) } })
                Stepper("Termina às", "${to}h", { if (to > from + 1) save { s.putLong("chTo", (to - 1).toLong()) } },
                    { if (to < 23) save { s.putLong("chTo", (to + 1).toLong()) } })
                val next = s.getLong("chNext", 0)
                if (on && next > System.currentTimeMillis()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Próximo: " + Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE HH:mm", java.util.Locale("pt", "BR"))),
                        color = Hub.Faint, fontSize = 12.sp, fontFamily = Mono)
                }
            }
        }

        // ---------- nível ----------
        item {
            GlassCard(radius = 26.dp, padding = 16.dp) {
                Label("Nível", Hub.Text)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Challenges.LEVELS.forEachIndexed { i, l -> Opt(l, level == i, Modifier.weight(1f)) { save { s.putLong("chLevel", i.toLong()) } } }
                }
            }
        }

        // ---------- tipos ----------
        item {
            GlassCard(radius = 26.dp, padding = 16.dp) {
                Label("Tipos de desafio", Hub.Text)
                Spacer(Modifier.height(8.dp))
                Challenges.TYPES.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        row.forEach { t ->
                            val sel = t.id in types
                            Opt("${t.emoji} ${t.name}", sel, Modifier.weight(1f)) {
                                val nt = if (sel) types - t.id else types + t.id
                                if (nt.isNotEmpty()) save { s.putString("chTypes", nt.joinToString(",")) }
                            }
                        }
                    }
                }
            }
        }

        // ---------- pausa do jogo ----------
        item {
            GlassCard(radius = 26.dp, padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🎮 Pausa do jogo", color = Hub.Text, fontWeight = FontWeight.SemiBold)
                        Text("Jogando muito tempo seguido no celular? Chega um desafio físico rápido. Vale todo dia.", color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    GlowToggle(gbOn, { v -> save { s.putBool("gbOn", v) } })
                }
                if (gbOn) {
                    Spacer(Modifier.height(8.dp))
                    val opts = listOf(30, 45, 60, 90, 120)
                    Stepper("Depois de", "${gbMin} min", { opts.lastOrNull { it < gbMin }?.let { v -> save { s.putLong("gbMin", v.toLong()) } } },
                        { opts.firstOrNull { it > gbMin }?.let { v -> save { s.putLong("gbMin", v.toLong()) } } })
                    if (!com.galvas.hub.system.Turbo.active(ctx) || !com.galvas.hub.system.Turbo.hasUsage(ctx)) Text("Para funcionar, ligue os Extras em Mais > Barra e extras.", color = Hub.Yellow, fontSize = 12.sp)
                }
            }
        }

        // ---------- só em casa ----------
        item {
            GlassCard(radius = 26.dp, padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Só quando eu estiver em casa", color = Hub.Text, fontWeight = FontWeight.SemiBold)
                        Text(if (hasHome) "Casa salva ✓" else "Salve sua casa estando nela", color = Hub.Muted, fontSize = 12.sp)
                    }
                    GlowToggle(onlyHome, { v -> save { s.putBool("chHome", v) } })
                }
                if (onlyHome) {
                    Spacer(Modifier.height(12.dp))
                    PillButton(if (hasHome) "Estou em casa: atualizar" else "Estou em casa agora: salvar", Color.White, Color.Black, Modifier.fillMaxWidth()) {
                        locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Para o app saber que você está em casa com ele fechado, a localização precisa estar em \"Permitir o tempo todo\". " +
                        "Se não der para saber onde você está, o desafio chega mesmo assim.", color = Hub.Faint, fontSize = 11.sp, lineHeight = 15.sp)
                    Text("Abrir permissão de localização", color = Hub.Blue, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp).clickable {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    })
                }
            }
        }
    }
}

@Composable
private fun Opt(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Color.White else Color(0xFF1C1C1E)).clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) Color.Black else Hub.Text, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) }
}

@Composable
private fun Stepper(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Hub.Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Row(Modifier.clip(CircleShape).background(Color(0xFF1C1C1E)), verticalAlignment = Alignment.CenterVertically) {
            Text("−", color = Hub.Text, fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = minus).padding(horizontal = 14.dp, vertical = 5.dp))
            Text(value, color = Hub.Text, fontSize = 15.sp, fontFamily = Mono, modifier = Modifier.widthIn(min = 36.dp))
            Text("+", color = Hub.Text, fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = plus).padding(horizontal = 14.dp, vertical = 5.dp))
        }
    }
}
