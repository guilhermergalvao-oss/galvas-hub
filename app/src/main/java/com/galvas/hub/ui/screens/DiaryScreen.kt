package com.galvas.hub.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.Store
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.voice.Ai
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Uma página do diário: o que você falou, o resumo da IA e o humor (1 a 5). */
private data class DiaryEntry(val id: Long, val text: String, val summary: String, val level: Int)

private fun loadDiary(s: Store): List<DiaryEntry> = runCatching {
    val a = JSONArray(s.getString("diary", "[]"))
    (0 until a.length()).map { val o = a.getJSONObject(it); DiaryEntry(o.getLong("id"), o.optString("text"), o.optString("sum"), o.optInt("lv", 3)) }
}.getOrDefault(emptyList())

private fun saveDiary(s: Store, list: List<DiaryEntry>) = s.putString("diary", JSONArray().apply {
    list.take(400).forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("sum", it.summary).put("lv", it.level)) }
}.toString())

/**
 * Diário de voz: você fala como foi o dia, a IA escreve um resumo curto e entende o seu humor.
 * Cada página também vira um registro no Humor (com a etiqueta "Diário").
 */
@Composable
fun DiaryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember { Store(ctx) }
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf(loadDiary(s)) }
    var text by remember { mutableStateOf("") }
    var level by remember { mutableIntStateOf(0) } // 0 = a IA escolhe
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Long?>(null) }

    val speak = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (said.isNotBlank()) text = (text.trim() + " " + said.replaceFirstChar { it.uppercase() } + ".").trim()
        }
    }
    fun listen() = runCatching {
        speak.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Como foi o seu dia?")
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L))
    }.onFailure { note = "O reconhecimento de voz não abriu. Você pode digitar." }

    fun save() {
        if (text.isBlank() || busy) return
        busy = true; note = "Escrevendo o resumo…"
        scope.launch {
            val sys = """
                Você escreve o diário do Guilherme a partir do que ele falou sobre o dia.
                Responda só JSON: {"resumo": "2 a 3 frases em primeira pessoa, naturais, em português do Brasil", "humor": 1 a 5, "tags": ["até 3 palavras curtas"]}
                humor: 1 = péssimo, 2 = não muito bem, 3 = ok, 4 = bem, 5 = muito bem. Não invente fatos.
            """.trimIndent()
            val (a, err) = Ai.generate(s, sys, JSONArray().put(Ai.textPart(text.trim())), maxTokens = 400, temp = 0.5, json = true)
            val o = a?.let { runCatching { JSONObject(it) }.getOrNull() }
            val sum = o?.optString("resumo")?.ifBlank { null } ?: text.trim()
            val lv = if (level > 0) level else (o?.optInt("humor", 3) ?: 3).coerceIn(1, 5)
            val tags = listOf("Diário") + (o?.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.getString(it).replaceFirstChar { c -> c.uppercase() } } } ?: emptyList())
            val e = DiaryEntry(System.currentTimeMillis(), text.trim(), sum, lv)
            list = listOf(e) + list; saveDiary(s, list)
            MoodState(s).add(lv, tags.take(4), sum)
            text = ""; level = 0; busy = false
            note = if (o == null) "Salvei o que você falou (sem resumo: ${err ?: "a IA não respondeu"})." else "Salvo no diário e no seu humor ✓"
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Label("Fale, a IA escreve")
                    Text("Diário de voz", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
            }
        }
        item {
            GlassCard(radius = 30.dp, padding = 18.dp, glow = Hub.Purple) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Como foi o seu dia?", color = Hub.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text("Toque no microfone e fale. Dá para falar mais de uma vez.", color = Hub.Muted, fontSize = 12.sp)
                    }
                    Box(Modifier.size(64.dp).clip(CircleShape).background(Hub.Purple).clickable { listen() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Mic, "Falar", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().heightIn(min = 90.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF141416)).padding(14.dp)) {
                    if (text.isEmpty()) Text("O que você falar aparece aqui (dá para corrigir digitando)", color = Hub.Faint, fontSize = 14.sp)
                    BasicTextField(text, { text = it }, textStyle = TextStyle(color = Hub.Text, fontSize = 15.sp, lineHeight = 21.sp),
                        cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(12.dp))
                Text("Humor (ou deixe a IA escolher)", color = Hub.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    (1..5).forEach { lv ->
                        Box(Modifier.size(44.dp).clip(CircleShape).background(if (level == lv) Color.White.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable { level = if (level == lv) 0 else lv }.padding(4.dp)) { MoodBlob(lv, Modifier.fillMaxSize()) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                PillButton(if (busy) "Salvando…" else "Salvar no diário", Color.White, Color.Black, Modifier.fillMaxWidth()) { save() }
                note?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Hub.Green, fontSize = 13.sp) }
            }
        }
        if (list.isEmpty()) item { Empty("Seu diário ainda está vazio. Conte como foi hoje: o que fez, o que sentiu, o que deu certo.") }
        items(list, key = { it.id }) { e ->
            val z = Instant.ofEpochMilli(e.id).atZone(ZoneId.systemDefault())
            val day = when (z.toLocalDate()) {
                LocalDate.now() -> "Hoje"; LocalDate.now().minusDays(1) -> "Ontem"
                else -> z.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale("pt", "BR")))
            }
            GlassCard(radius = 24.dp, padding = 14.dp) {
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.clickable { open = if (open == e.id) null else e.id }) {
                    MoodBlob(e.level, Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("$day · " + z.format(DateTimeFormatter.ofPattern("HH:mm")) + " · " + MoodNames[e.level], color = Hub.Muted, fontSize = 12.sp)
                        Text(e.summary, color = Hub.Text, fontSize = 15.sp, lineHeight = 21.sp)
                        if (open == e.id && e.text != e.summary) {
                            Spacer(Modifier.height(8.dp))
                            Text("O que você falou: " + e.text, color = Hub.Faint, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                    }
                    if (open == e.id) Icon(Icons.Rounded.DeleteOutline, "Apagar", tint = Hub.Faint, modifier = Modifier.clip(CircleShape)
                        .clickable { list = list.filter { it.id != e.id }; saveDiary(s, list) }.padding(6.dp))
                }
            }
        }
    }
}
