package com.galvas.hub.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.galvas.hub.data.Store
import com.galvas.hub.system.Expense
import com.galvas.hub.system.Expenses
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val BR = Locale("pt", "BR")
private fun reais(v: Double) = "R$ " + NumberFormat.getNumberInstance(BR).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }.format(v)

private fun catColor(c: String) = when (c) {
    "Alimentação" -> Hub.Orange; "Transporte" -> Hub.Blue; "Escola" -> Hub.Purple; "Lazer" -> Hub.Pink
    "Roupas" -> Hub.Yellow; "Casa" -> Hub.Green; "Saúde" -> Color(0xFF4DD0E1); else -> Color(0xFF8E8E93)
}
private fun catIcon(c: String): ImageVector = when (c) {
    "Alimentação" -> Icons.Rounded.Fastfood; "Transporte" -> Icons.Rounded.DirectionsBus; "Escola" -> Icons.Rounded.School
    "Lazer" -> Icons.Rounded.SportsEsports; "Roupas" -> Icons.Rounded.Checkroom; "Casa" -> Icons.Rounded.Home
    "Saúde" -> Icons.Rounded.LocalHospital; else -> Icons.Rounded.Payments
}

/** Gastos do mês: anotados por voz ("gastei 15 reais no lanche") ou aqui. */
@Composable
fun ExpensesScreen(onVault: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(Expenses.load(ctx)) }
    var month by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var adding by remember { mutableStateOf(false) }
    val inMonth = list.filter { Expenses.monthOf(it) == month }.sortedByDescending { it.time }
    val total = inMonth.sumOf { it.amount }
    val prev = Expenses.monthTotal(list, month.minusMonths(1))
    val byCat = inMonth.groupBy { it.cat }.mapValues { e -> e.value.sumOf { it.amount } }.entries.sortedByDescending { it.value }
    val vaultTotal = remember { VaultState(Store(ctx)).goals.sumOf { it.balance } }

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
                    Label("Para onde foi o dinheiro")
                    Text("Gastos", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
                SquareButton(Icons.Rounded.Add, "Anotar gasto") { adding = true }
            }
        }
        item {
            GlassCard(radius = 30.dp, padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ChevronLeft, "Mês anterior", tint = Hub.Muted, modifier = Modifier.size(34.dp).clip(CircleShape).clickable { month = month.minusMonths(1) }.padding(5.dp))
                    Text(month.format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", BR)).replaceFirstChar { it.uppercase() },
                        color = Hub.Text, fontSize = 15.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Icon(Icons.Rounded.ChevronRight, "Próximo mês", tint = Hub.Muted, modifier = Modifier.size(34.dp).clip(CircleShape).clickable {
                        if (month < LocalDate.now().withDayOfMonth(1)) month = month.plusMonths(1) }.padding(5.dp))
                }
                Spacer(Modifier.height(10.dp))
                Text(reais(total), color = Hub.Text, fontSize = 40.sp, fontFamily = Mono)
                if (prev > 0) {
                    val diff = (total - prev) / prev * 100
                    Text((if (diff >= 0) "↗ " else "↘ ") + "%.0f%% ".format(kotlin.math.abs(diff)) + "em relação ao mês passado",
                        color = if (diff > 0) Hub.Pink else Hub.Green, fontSize = 13.sp)
                }
                Spacer(Modifier.height(14.dp))
                // barra empilhada por categoria
                if (total > 0) Row(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape)) {
                    byCat.forEach { (c, v) -> Box(Modifier.weight((v / total).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(catColor(c))) }
                }
                Spacer(Modifier.height(12.dp))
                byCat.forEach { (c, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(catColor(c)))
                        Spacer(Modifier.width(10.dp))
                        Text(c, color = Hub.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("${(v / total * 100).toInt()}%", color = Hub.Muted, fontSize = 12.sp, fontFamily = Mono)
                        Spacer(Modifier.width(10.dp))
                        Text(reais(v), color = Hub.Text, fontSize = 14.sp, fontFamily = Mono)
                    }
                }
                if (total == 0.0) Text("Nada anotado neste mês. Fale para o assistente: \"gastei 15 reais no lanche\".", color = Hub.Muted, fontSize = 13.sp)
            }
        }
        // ligado ao Cofre
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF161618)).clickable { onVault() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Savings, null, tint = Hub.Pink)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Cofre: ${reais(vaultTotal)} guardados", color = Hub.Text, fontWeight = FontWeight.Medium)
                    Text(
                        if (total > 0 && vaultTotal > 0) "Você gastou neste mês ${"%.0f".format(total / vaultTotal * 100)}% do que tem guardado."
                        else "Toque para ver suas metas", color = Hub.Muted, fontSize = 12.sp,
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = Hub.Muted)
            }
        }
        if (inMonth.isNotEmpty()) item { Label("Anotações", Hub.Text) }
        inMonth.forEach { e ->
            item(key = e.id) { ExpenseRow(e) { list = list.filter { it.id != e.id }; Expenses.save(ctx, list) } }
        }
    }

    if (adding) AddExpenseDialog(onAdd = { v, d -> Expenses.add(ctx, v, d); list = Expenses.load(ctx); adding = false }) { adding = false }
}

@Composable
private fun ExpenseRow(e: Expense, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF121214)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(catColor(e.cat).copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(catIcon(e.cat), null, tint = catColor(e.cat), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.desc, color = Hub.Text, fontSize = 14.sp, maxLines = 1)
            Text(java.time.Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM · HH:mm")) + " · " + e.cat,
                color = Hub.Faint, fontSize = 11.sp)
        }
        Text(reais(e.amount), color = Hub.Text, fontFamily = Mono, fontSize = 14.sp)
        Icon(Icons.Rounded.Close, "Apagar", tint = Hub.Faint, modifier = Modifier.size(32.dp).clip(CircleShape).clickable { onDelete() }.padding(7.dp))
    }
}

@Composable
private fun AddExpenseDialog(onAdd: (Double, String) -> Unit, onClose: () -> Unit) {
    var v by remember { mutableStateOf("") }
    var d by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF121213)).padding(20.dp)) {
            Text("Anotar gasto", color = Hub.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            listOf(Triple(v, "Valor (ex: 15,50)", true), Triple(d, "Com o quê? (ex: lanche, uber)", false)).forEachIndexed { i, (value, hint, num) ->
                Box(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (value.isEmpty()) Text(hint, color = Hub.Faint, fontSize = 14.sp)
                    BasicTextField(value, { if (i == 0) v = it else d = it }, singleLine = true,
                        keyboardOptions = if (num) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
                        textStyle = TextStyle(color = Hub.Text, fontSize = 15.sp), cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
                }
            }
            if (d.isNotBlank()) Text("Categoria: ${Expenses.categorize(d)}", color = Hub.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancelar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { onClose() }
                PillButton("Salvar", Color.White, Color.Black, Modifier.weight(1f)) {
                    (if (v.contains(',')) v.replace(".", "").replace(',', '.') else v).trim().toDoubleOrNull()?.takeIf { it > 0 }?.let { onAdd(it, d.ifBlank { "Gasto" }) }
                }
            }
        }
    }
}
