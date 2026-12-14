package com.galvas.hub.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.galvas.hub.data.Store
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Cofre: só um REGISTRO do dinheiro que você guardou (o dinheiro de verdade fica no seu banco).
 * Cada meta é um "cartão" da carteira.
 */
data class VaultMove(val time: Long, val amount: Double, val note: String)
data class VaultGoal(val id: Long, val name: String, val target: Double, val color: Int, val moves: List<VaultMove>) {
    val balance get() = moves.sumOf { it.amount }
}

private val CARD_GRADIENTS = listOf(
    listOf(Color(0xFFFF4FA3), Color(0xFFE9E4F5)),
    listOf(Color(0xFF8FD3A8), Color(0xFF2F6F5C)),
    listOf(Color(0xFF6FA8FF), Color(0xFF1C2E6B)),
    listOf(Color(0xFFFFB35C), Color(0xFF8A2E10)),
    listOf(Color(0xFFB79CFF), Color(0xFF3A1F7A)),
)

private fun money(v: Double) = "R$ " + NumberFormat.getNumberInstance(Locale("pt", "BR")).apply {
    minimumFractionDigits = 2; maximumFractionDigits = 2
}.format(v)

class VaultState(private val store: Store) {
    val goals = mutableStateListOf<VaultGoal>().apply { addAll(load()) }
    var bankPkg by mutableStateOf(store.getString("vaultBank", ""))

    private fun load(): List<VaultGoal> {
        val a = JSONArray(store.getString("vault", "[]"))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val m = o.getJSONArray("moves")
            VaultGoal(o.getLong("id"), o.getString("name"), o.getDouble("target"), o.getInt("color"),
                (0 until m.length()).map { k -> m.getJSONObject(k).let { VaultMove(it.getLong("t"), it.getDouble("a"), it.optString("n")) } })
        }
    }

    private fun save() = store.putString("vault", JSONArray().apply {
        goals.forEach { g ->
            put(JSONObject().put("id", g.id).put("name", g.name).put("target", g.target).put("color", g.color)
                .put("moves", JSONArray().apply { g.moves.forEach { put(JSONObject().put("t", it.time).put("a", it.amount).put("n", it.note)) } }))
        }
    }.toString())

    fun add(name: String, target: Double, color: Int) { goals.add(VaultGoal(System.currentTimeMillis(), name.trim(), target, color, emptyList())); save() }
    fun move(id: Long, amount: Double, note: String) {
        val i = goals.indexOfFirst { it.id == id }; if (i < 0) return
        goals[i] = goals[i].copy(moves = goals[i].moves + VaultMove(System.currentTimeMillis(), amount, note)); save()
    }
    fun delete(id: Long) { goals.removeAll { it.id == id }; save() }
    fun setBank(pkg: String) { bankPkg = pkg; store.putString("vaultBank", pkg) }
}

@Composable
fun VaultScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val vault = remember { VaultState(Store(ctx)) }
    var selected by remember { mutableStateOf(vault.goals.firstOrNull()?.id) }
    var creating by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Boolean?>(null) } // true = guardar, false = retirar
    var pickingBank by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }

    val total = vault.goals.sumOf { it.balance }
    val goal = vault.goals.firstOrNull { it.id == selected } ?: vault.goals.firstOrNull()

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
                    Label("Registro do que você guardou")
                    Text("Cofre", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
                SquareButton(Icons.Rounded.Add, "Nova meta") { creating = true }
            }
        }

        // ----- carteira: cartões empilhados -----
        item {
            Box(Modifier.fillMaxWidth().animateContentSize()) {
                val others = vault.goals.filter { it.id != goal?.id }.take(3)
                others.forEachIndexed { i, g ->
                    val grad = CARD_GRADIENTS[g.color % CARD_GRADIENTS.size]
                    Row(
                        Modifier.padding(horizontal = (18 - i * 6).dp).offset(y = (i * 38).dp).fillMaxWidth().height(90.dp)
                            .clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(grad))
                            .clickable { selected = g.id }.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Rounded.CreditCard, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(g.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                // cartão da frente (preto)
                val top by animateDpAsState((others.size * 38).dp, spring(dampingRatio = 0.8f), label = "front")
                Column(
                    Modifier.padding(top = top).fillMaxWidth().shadow(20.dp, RoundedCornerShape(30.dp)).clip(RoundedCornerShape(30.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF1E1E20), Color(0xFF0D0D0E))))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(30.dp)).padding(20.dp),
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(CircleShape).background(Color(0x33FFFFFF)))
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AccountBalanceWallet, null, tint = Hub.Muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(goal?.name ?: "Seu cofre", color = Hub.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Box(Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF2A2A2C)).clickable { if (goal != null) moving = true else creating = true },
                            contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, "Guardar", tint = Color.White) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(money(goal?.balance ?: total), color = Color.White, fontSize = 36.sp, fontFamily = Mono)
                    Text(if (goal != null) "Guardado nesta meta" else "Total guardado", color = Hub.Muted, fontSize = 12.sp)
                }
            }
        }

        if (goal == null) {
            item { Empty("Crie sua primeira meta no + lá em cima (ex: Moto, Viagem, Reserva).") }
        } else {
            // ----- progresso e barras da semana (referência "Portfolio") -----
            item { GoalCard(goal) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Retirar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { moving = false }
                    PillButton("Guardar", Color.White, Color.Black, Modifier.weight(1f)) { moving = true }
                }
            }
            item {
                val bank = apps.firstOrNull { it.pkg == vault.bankPkg }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF161618))
                        .clickable {
                            val launch = ctx.packageManager.getLaunchIntentForPackage(vault.bankPkg)
                            if (launch != null) ctx.startActivity(launch) else pickingBank = true
                        }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(bank?.icon)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (bank != null) "Abrir ${bank.label}" else "Escolher o app do seu banco", color = Hub.Text, fontWeight = FontWeight.Medium)
                        Text("Para fazer a transferência de verdade", color = Hub.Muted, fontSize = 12.sp)
                    }
                    if (bank != null) Text("trocar", color = Hub.Muted, fontSize = 12.sp, modifier = Modifier.clickable { pickingBank = true }.padding(6.dp))
                }
            }
            item { Label("Histórico", Hub.Text) }
            goal.moves.sortedByDescending { it.time }.take(30).forEach { m ->
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (m.amount >= 0) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward, null,
                            tint = if (m.amount >= 0) Hub.Green else Hub.Pink, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.note.ifBlank { if (m.amount >= 0) "Guardei" else "Retirei" }, color = Hub.Text, fontSize = 14.sp)
                            Text(Instant.ofEpochMilli(m.time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM · HH:mm")),
                                color = Hub.Faint, fontSize = 11.sp, fontFamily = Mono)
                        }
                        Text((if (m.amount >= 0) "+" else "−") + money(kotlin.math.abs(m.amount)), color = if (m.amount >= 0) Hub.Green else Hub.Pink, fontFamily = Mono)
                    }
                }
            }
            item {
                Text("Apagar esta meta", color = Hub.Faint, fontSize = 12.sp,
                    modifier = Modifier.clickable { vault.delete(goal.id); selected = vault.goals.firstOrNull()?.id }.padding(vertical = 8.dp))
            }
        }
        item {
            Text("O Cofre não guarda dinheiro: ele só registra o que você separou. O dinheiro fica seguro no seu banco (ex.: caixinhas).",
                color = Hub.Faint, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }

    if (creating) NewGoalDialog(onCreate = { n, t, c -> vault.add(n, t, c); selected = vault.goals.last().id; creating = false }) { creating = false }
    moving?.let { deposit ->
        if (goal != null) AmountDialog(if (deposit) "Quanto você guardou?" else "Quanto você tirou?", onDone = { v, note ->
            vault.move(goal.id, if (deposit) v else -v, note); moving = null
        }) { moving = null }
    }
    if (pickingBank) AppPicker(apps = apps, onPick = { vault.setBank(it.pkg); pickingBank = false }, onClose = { pickingBank = false })
}

@Composable
private fun GoalCard(g: VaultGoal) {
    val grad = CARD_GRADIENTS[g.color % CARD_GRADIENTS.size]
    val pct = if (g.target > 0) (g.balance / g.target).toFloat().coerceIn(0f, 1f) else 0f
    val today = LocalDate.now()
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val perDay = days.map { d -> g.moves.filter { Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate() == d && it.amount > 0 }.sumOf { it.amount } }
    val max = (perDay.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Brush.verticalGradient(listOf(grad[0].copy(alpha = 0.9f), grad[1])))
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Meta: " + money(g.target), color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("${(pct * 100).toInt()}%", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.8f)).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxWidth(pct).fillMaxHeight().clip(CircleShape).background(Color.White))
        }
        Spacer(Modifier.height(14.dp))
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val slot = size.width / 7f
            val bw = slot * 0.5f
            perDay.forEachIndexed { i, v ->
                val x = i * slot + (slot - bw) / 2
                drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(x, 0f), Size(bw, size.height), CornerRadius(bw / 2))
                val h = (v / max).toFloat() * size.height
                if (h > 0) drawRoundRect(Color.White, Offset(x, size.height - h), Size(bw, h), CornerRadius(bw / 2))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            days.forEach { d ->
                Text(d.format(DateTimeFormatter.ofPattern("EEE", Locale("pt", "BR"))).take(3), color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, number: Boolean = false) {
    Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (value.isEmpty()) Text(hint, color = Hub.Faint, fontSize = 14.sp)
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = Hub.Text, fontSize = 15.sp),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
            cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
    }
}

private fun parseMoney(s: String) = s.replace("R$", "").replace(".", "").replace(",", ".").trim().toDoubleOrNull()

@Composable
private fun NewGoalDialog(onCreate: (String, Double, Int) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(0) }
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF121213)).padding(20.dp)) {
            Text("Nova meta", color = Hub.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp)); Field(name, { name = it }, "Nome (ex: Moto, Viagem, Reserva)")
            Spacer(Modifier.height(10.dp)); Field(target, { target = it }, "Quanto quer juntar (ex: 5.000,00)", number = true)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CARD_GRADIENTS.forEachIndexed { i, g ->
                    Box(Modifier.size(if (i == color) 34.dp else 28.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(g))
                        .border(2.dp, if (i == color) Color.White else Color.Transparent, RoundedCornerShape(10.dp)).clickable { color = i })
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancelar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { onClose() }
                PillButton("Criar", Color.White, Color.Black, Modifier.weight(1f)) {
                    if (name.isNotBlank()) onCreate(name, parseMoney(target) ?: 0.0, color)
                }
            }
        }
    }
}

@Composable
private fun AmountDialog(title: String, onDone: (Double, String) -> Unit, onClose: () -> Unit) {
    var v by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF121213)).padding(20.dp)) {
            Text(title, color = Hub.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp)); Field(v, { v = it }, "Valor (ex: 50,00)", number = true)
            Spacer(Modifier.height(10.dp)); Field(note, { note = it }, "Anotação (opcional)")
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancelar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { onClose() }
                PillButton("Salvar", Color.White, Color.Black, Modifier.weight(1f)) { parseMoney(v)?.takeIf { it > 0 }?.let { onDone(it, note) } }
            }
        }
    }
}
