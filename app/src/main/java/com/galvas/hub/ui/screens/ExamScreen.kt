package com.galvas.hub.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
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
import com.galvas.hub.system.Exam
import com.galvas.hub.system.ExamQ
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Modo prova: matérias guardadas, lembrete diário e o treino de 10 minutos. */
@Composable
fun ExamScreen(onBack: () -> Unit, onDocs: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember { Store(ctx) }
    var rev by remember { mutableIntStateOf(0) }
    val sets = remember(rev) { Exam.sets(s) }
    val today = remember(rev) { Exam.today(s) }
    val streak = remember(rev) { Exam.streak(s) }
    val on = remember(rev) { Exam.on(s) }
    val hour = remember(rev) { Exam.hour(s) }
    var training by remember { mutableStateOf<Long?>(null) } // id da matéria, ou 0 = todas
    fun save(block: () -> Unit) { block(); Exam.schedule(ctx); rev++ }

    training?.let { id ->
        val qs = (if (id == 0L) sets.flatMap { it.qs } else sets.firstOrNull { it.id == id }?.qs.orEmpty())
        Training(qs, s) { training = null; rev++ }
        return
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
                    Label("10 minutos por dia")
                    Text("Modo prova", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
                GlowToggle(on, { v -> save { s.putBool("exOn", v) } }, Hub.Blue)
            }
        }
        item {
            GlassCard(radius = 30.dp, padding = 18.dp, glow = Hub.Blue) {
                val min = today.third / 60
                Text("Hoje", color = Hub.Muted, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${minOf(min, Exam.SESSION_MIN)}/${Exam.SESSION_MIN} min", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, fontFamily = Mono)
                    Spacer(Modifier.width(10.dp))
                    Text("${today.second}/${today.first} certas · 🔥 $streak dia(s)", color = Hub.Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color(0xFF232325))) {
                    Box(Modifier.fillMaxWidth((min / Exam.SESSION_MIN.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(Hub.Blue))
                }
                Spacer(Modifier.height(14.dp))
                if (sets.isNotEmpty()) PillButton("Treinar agora", Color.White, Color.Black, Modifier.fillMaxWidth()) { training = 0L }
                else PillButton("Mandar uma apostila", Color.White, Color.Black, Modifier.fillMaxWidth()) { onDocs() }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Lembrete todo dia às", color = Hub.Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("−", color = Hub.Text, fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable { if (hour > 6) save { s.putLong("exHour", hour - 1L) } }.padding(horizontal = 12.dp, vertical = 4.dp))
                    Text("${hour}h", color = Hub.Text, fontFamily = Mono)
                    Text("+", color = Hub.Text, fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable { if (hour < 23) save { s.putLong("exHour", hour + 1L) } }.padding(horizontal = 12.dp, vertical = 4.dp))
                }
            }
        }
        if (sets.isEmpty()) item {
            Empty("Abra o Leitor de documentos, mande as fotos ou o PDF da matéria e toque em \"Modo prova\". A IA cria as perguntas e o app te testa um pouco todo dia até a prova.")
        } else {
            item { Label("Matérias", Hub.Text) }
            items(sets, key = { it.id }) { set ->
                val days = if (set.date >= 0) set.date - LocalDate.now().toEpochDay() else null
                GlassCard(radius = 24.dp, padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { training = set.id }) {
                            Text(set.title, color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text("${set.qs.size} perguntas · " + when {
                                days == null -> "sem data de prova"
                                days < 0 -> "prova já passou"
                                days == 0L -> "prova HOJE"
                                days == 1L -> "prova amanhã"
                                else -> "prova em $days dias (" + LocalDate.ofEpochDay(set.date).format(DateTimeFormatter.ofPattern("dd/MM", Locale("pt", "BR"))) + ")"
                            }, color = if (days != null && days in 0..2) Hub.Orange else Hub.Muted, fontSize = 12.sp)
                        }
                        Text("Data", color = Hub.Blue, fontSize = 13.sp, modifier = Modifier.clip(CircleShape).clickable {
                            val d = if (set.date >= 0) LocalDate.ofEpochDay(set.date) else LocalDate.now().plusDays(7)
                            DatePickerDialog(ctx, { _, y, m, dd -> save { Exam.setDate(s, set.id, LocalDate.of(y, m + 1, dd).toEpochDay()) } },
                                d.year, d.monthValue - 1, d.dayOfMonth).show()
                        }.padding(horizontal = 10.dp, vertical = 6.dp))
                        Icon(Icons.Rounded.DeleteOutline, "Apagar", tint = Hub.Faint, modifier = Modifier.clip(CircleShape)
                            .clickable { save { Exam.delete(s, set.id) } }.padding(6.dp))
                    }
                }
            }
            item { Text("Toque numa matéria para treinar só ela. Para adicionar outra, use o Leitor de documentos.", color = Hub.Faint, fontSize = 12.sp) }
        }
    }
}

/** O treino: 10 minutos de perguntas sorteadas, com a explicação depois de cada resposta. */
@Composable
private fun Training(all: List<ExamQ>, s: Store, onClose: () -> Unit) {
    if (all.isEmpty()) { onClose(); return }
    var left by remember { mutableIntStateOf(Exam.SESSION_MIN * 60) }
    var deck by remember { mutableStateOf(all.shuffled()) }
    var idx by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    var asked by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var right by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    val finished = left <= 0
    LaunchedEffect(Unit) { while (left > 0) { delay(1000); left-- } }
    val q = deck[idx % deck.size]

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SquareButton(Icons.Rounded.Close, "Sair") { onClose() }
            Spacer(Modifier.weight(1f))
            Text("%d:%02d".format(left / 60, left % 60), color = if (left < 60) Hub.Orange else Hub.Text, fontSize = 22.sp, fontFamily = Mono)
            Spacer(Modifier.width(14.dp))
            Text("$right/$total", color = Hub.Green, fontSize = 18.sp, fontFamily = Mono)
        }
        Spacer(Modifier.height(24.dp))
        if (finished && chosen == null) {
            Text("Treino de hoje feito! 🎉", color = Hub.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("Você acertou $right de $total.", color = Hub.Muted, fontSize = 16.sp)
            Spacer(Modifier.height(20.dp))
            PillButton("Continuar treinando", Color(0xFF232325), Hub.Text, Modifier.fillMaxWidth()) { left = 5 * 60 }
            Spacer(Modifier.height(10.dp))
            PillButton("Fechar", Color.White, Color.Black, Modifier.fillMaxWidth()) { onClose() }
            return@Column
        }
        Text(q.q, color = Hub.Text, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, lineHeight = 27.sp)
        Spacer(Modifier.height(18.dp))
        q.o.forEachIndexed { i, o ->
            val c = chosen
            val bg = when {
                c == null -> Color(0xFF1C1C1E)
                i == q.a -> Hub.Green.copy(alpha = 0.25f)
                i == c -> Color(0xFFFF4D6A).copy(alpha = 0.25f)
                else -> Color(0xFF141416)
            }
            val border = when { c != null && i == q.a -> Hub.Green; c == i -> Color(0xFFFF4D6A); else -> Color.Transparent }
            Text(o, color = Hub.Text, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp))
                .background(bg).border(1.5.dp, border, RoundedCornerShape(18.dp))
                .clickable(enabled = c == null) {
                    chosen = i; total++
                    val ok = i == q.a; if (ok) right++
                    Exam.record(s, ok, ((System.currentTimeMillis() - asked) / 1000).toInt().coerceIn(1, 180))
                }.padding(16.dp))
        }
        chosen?.let { c ->
            Spacer(Modifier.height(6.dp))
            Text(if (c == q.a) "Certa! " + q.e else "A certa é: ${q.o[q.a]}. " + q.e, color = if (c == q.a) Hub.Green else Hub.Muted, fontSize = 14.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(16.dp))
            PillButton(if (finished) "Ver resultado" else "Próxima", Color.White, Color.Black, Modifier.fillMaxWidth()) {
                chosen = null; asked = System.currentTimeMillis()
                idx++; if (idx >= deck.size) { idx = 0; deck = all.shuffled() }
            }
        }
    }
}
