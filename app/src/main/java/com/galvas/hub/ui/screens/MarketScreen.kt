package com.galvas.hub.ui.screens

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.Store
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

// ===================== Letreiro de pontinhos (5x7) =====================

private val GLYPHS: Map<Char, List<String>> = mapOf(
    '0' to listOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
    '1' to listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
    '2' to listOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
    '3' to listOf("11111", "00010", "00100", "00010", "00001", "10001", "01110"),
    '4' to listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
    '5' to listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
    '6' to listOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
    '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
    '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
    '9' to listOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
    'A' to listOf("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
    'B' to listOf("11110", "10001", "10001", "11110", "10001", "10001", "11110"),
    'C' to listOf("01110", "10001", "10000", "10000", "10000", "10001", "01110"),
    'D' to listOf("11100", "10010", "10001", "10001", "10001", "10010", "11100"),
    'E' to listOf("11111", "10000", "10000", "11110", "10000", "10000", "11111"),
    'F' to listOf("11111", "10000", "10000", "11110", "10000", "10000", "10000"),
    'G' to listOf("01110", "10001", "10000", "10111", "10001", "10001", "01111"),
    'H' to listOf("10001", "10001", "10001", "11111", "10001", "10001", "10001"),
    'I' to listOf("01110", "00100", "00100", "00100", "00100", "00100", "01110"),
    'J' to listOf("00111", "00010", "00010", "00010", "00010", "10010", "01100"),
    'K' to listOf("10001", "10010", "10100", "11000", "10100", "10010", "10001"),
    'L' to listOf("10000", "10000", "10000", "10000", "10000", "10000", "11111"),
    'M' to listOf("10001", "11011", "10101", "10101", "10001", "10001", "10001"),
    'N' to listOf("10001", "10001", "11001", "10101", "10011", "10001", "10001"),
    'O' to listOf("01110", "10001", "10001", "10001", "10001", "10001", "01110"),
    'P' to listOf("11110", "10001", "10001", "11110", "10000", "10000", "10000"),
    'Q' to listOf("01110", "10001", "10001", "10001", "10101", "10010", "01101"),
    'R' to listOf("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
    'S' to listOf("01111", "10000", "10000", "01110", "00001", "00001", "11110"),
    'T' to listOf("11111", "00100", "00100", "00100", "00100", "00100", "00100"),
    'U' to listOf("10001", "10001", "10001", "10001", "10001", "10001", "01110"),
    'V' to listOf("10001", "10001", "10001", "10001", "10001", "01010", "00100"),
    'W' to listOf("10001", "10001", "10001", "10101", "10101", "10101", "01010"),
    'X' to listOf("10001", "10001", "01010", "00100", "01010", "10001", "10001"),
    'Y' to listOf("10001", "10001", "10001", "01010", "00100", "00100", "00100"),
    'Z' to listOf("11111", "00001", "00010", "00100", "01000", "10000", "11111"),
    '.' to listOf("00000", "00000", "00000", "00000", "00000", "01100", "01100"),
    ',' to listOf("00000", "00000", "00000", "00000", "01100", "00100", "01000"),
    '%' to listOf("11000", "11001", "00010", "00100", "01000", "10011", "00011"),
    '+' to listOf("00000", "00100", "00100", "11111", "00100", "00100", "00000"),
    '-' to listOf("00000", "00000", "00000", "11111", "00000", "00000", "00000"),
    '$' to listOf("00100", "01111", "10100", "01110", "00101", "11110", "00100"),
    ':' to listOf("00000", "01100", "01100", "00000", "01100", "01100", "00000"),
    '/' to listOf("00000", "00001", "00010", "00100", "01000", "10000", "00000"),
    '^' to listOf("00100", "01010", "10001", "00000", "00000", "00000", "00000"),
)

/** Texto em pontinhos de LED (como o letreiro da referência). [dotSize] = tamanho de cada ponto. */
@Composable
fun DotText(text: String, dotSize: androidx.compose.ui.unit.Dp, color: Color = Color.White, modifier: Modifier = Modifier) {
    val t = text.uppercase()
    val cols = t.length * 6 - 1
    Canvas(modifier.size(width = dotSize * cols.coerceAtLeast(1), height = dotSize * 7)) {
        val d = size.height / 7f
        t.forEachIndexed { ci, ch ->
            val g = GLYPHS[ch]
            for (row in 0 until 7) for (col in 0 until 5) {
                val on = g != null && g[row][col] == '1'
                val c = Offset((ci * 6 + col + 0.5f) * d, (row + 0.5f) * d)
                if (on) {
                    drawCircle(color.copy(alpha = 0.18f), d * 0.62f, c) // brilho
                    drawCircle(color, d * 0.36f, c)
                } else {
                    drawCircle(Color.White.copy(alpha = 0.05f), d * 0.3f, c)
                }
            }
        }
    }
}

// ===================== Dados de mercado (grátis, sem chave) =====================

data class Quote(
    val symbol: String,      // como você digitou: BTC, ETH, PETR4, IBOV, DOLAR
    val name: String,
    val price: Double,       // em reais
    val change: Double,      // % nas últimas 24h / no dia
    val points: List<Double>, // para o gráfico
    val crypto: Boolean,
)

private fun http(url: String): String {
    val con = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8000; readTimeout = 10000
        setRequestProperty("User-Agent", "Mozilla/5.0 GalvasHub")
        setRequestProperty("Accept", "application/json")
    }
    return con.inputStream.bufferedReader().use { it.readText() }.also { con.disconnect() }
}

private val CRYPTO_IDS = mapOf("BTC" to "bitcoin", "ETH" to "ethereum", "SOL" to "solana", "XRP" to "ripple", "DOGE" to "dogecoin", "USDT" to "tether")
private fun yahooSymbol(s: String): String = when (s) {
    "IBOV" -> "^BVSP"
    "DOLAR", "USD" -> "BRL=X"
    "EURO", "EUR" -> "EURBRL=X"
    else -> if (Regex("^[A-Z]{4}\\d{1,2}$").matches(s)) "$s.SA" else s
}

private suspend fun fetchQuotes(list: List<String>): List<Quote> = withContext(Dispatchers.IO) {
    val out = mutableListOf<Quote>()
    // cripto: CoinGecko (preço em reais + gráfico de 7 dias)
    val cryptos = list.filter { it in CRYPTO_IDS }
    if (cryptos.isNotEmpty()) runCatching {
        val ids = cryptos.joinToString(",") { CRYPTO_IDS.getValue(it) }
        val a = JSONArray(http("https://api.coingecko.com/api/v3/coins/markets?vs_currency=brl&ids=$ids&sparkline=true&price_change_percentage=24h"))
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val sym = CRYPTO_IDS.entries.first { it.value == o.getString("id") }.key
            val spark = o.optJSONObject("sparkline_in_7d")?.optJSONArray("price")
            out += Quote(sym, o.getString("name"), o.getDouble("current_price"), o.optDouble("price_change_percentage_24h", 0.0),
                (0 until (spark?.length() ?: 0)).map { spark!!.getDouble(it) }, true)
        }
    }
    // ações, índices e moedas: Yahoo Finance (gráfico do dia)
    list.filter { it !in CRYPTO_IDS }.forEach { s ->
        runCatching {
            val y = yahooSymbol(s)
            val j = JSONObject(http("https://query1.finance.yahoo.com/v8/finance/chart/${java.net.URLEncoder.encode(y, "UTF-8")}?range=1d&interval=15m"))
            val r = j.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
            val meta = r.getJSONObject("meta")
            val price = meta.getDouble("regularMarketPrice")
            val prev = meta.optDouble("chartPreviousClose", meta.optDouble("previousClose", price))
            val closes = r.optJSONObject("indicators")?.optJSONArray("quote")?.optJSONObject(0)?.optJSONArray("close")
            val pts = (0 until (closes?.length() ?: 0)).mapNotNull { k -> closes!!.optDouble(k).takeIf { !it.isNaN() } }
            val name = when (s) { "IBOV" -> "Ibovespa"; "DOLAR", "USD" -> "Dólar"; "EURO", "EUR" -> "Euro"; else -> meta.optString("shortName", s).ifBlank { s } }
            out += Quote(s, name, price, if (prev != 0.0) (price - prev) / prev * 100 else 0.0, pts, false)
        }
    }
    list.mapNotNull { s -> out.firstOrNull { it.symbol == s } }
}

private fun brl(v: Double, digits: Int = 2): String =
    NumberFormat.getNumberInstance(Locale("pt", "BR")).apply { minimumFractionDigits = digits; maximumFractionDigits = digits }.format(v)

// ===================== Tela =====================

@Composable
fun MarketScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var watch by remember { mutableStateOf(loadWatch(store)) }
    var quotes by remember { mutableStateOf<List<Quote>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf(watch.firstOrNull() ?: "BTC") }
    var adding by remember { mutableStateOf("") }

    LaunchedEffect(watch) {
        while (true) {
            val q = fetchQuotes(watch)
            if (q.isNotEmpty()) { quotes = q; error = false } else error = true
            loading = false
            delay(60_000)
        }
    }
    val cur = quotes.firstOrNull { it.symbol == sel } ?: quotes.firstOrNull()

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
                    Label("Atualiza a cada minuto")
                    Text("Bolsa e Bitcoin", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
            }
        }

        // ----- "aparelho" principal (estilo da referência do meio) -----
        item {
            if (cur == null) {
                GlassCard { Text(if (loading) "Carregando cotações…" else "Não consegui carregar as cotações agora. Confira a internet.", color = Hub.Muted) }
            } else {
                DeviceCard(cur, holding(store, cur.symbol))
            }
        }
        // botões de escolher o ativo (como os botões físicos da referência)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(watch) { s ->
                    val on = s == sel
                    Box(
                        Modifier.height(48.dp).widthIn(min = 76.dp).shadow(if (on) 0.dp else 6.dp, CircleShape)
                            .clip(CircleShape)
                            .background(if (on) Color.White else Brush.verticalGradient(listOf(Color(0xFFEDEDED), Color(0xFFCFCFCF))).let { Color(0xFFE2E2E2) })
                            .border(2.dp, if (on) Hub.Green else Color(0xFFBDBDBD), CircleShape)
                            .clickable { sel = s }.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(s, color = Color.Black, fontWeight = FontWeight.Bold, fontFamily = Mono) }
                }
            }
        }

        // ----- letreiros de LED de cada ativo -----
        items(quotes, key = { it.symbol }) { q -> LedCard(q, holding(store, q.symbol)) { sel = q.symbol } }

        // ----- quanto você tem (para calcular seu saldo) -----
        item { HoldingCard(store, sel) { watch = loadWatch(store) } }

        // ----- adicionar / remover ativos -----
        item {
            GlassCard(radius = 26.dp, padding = 16.dp) {
                Label("Acompanhar outro ativo", Hub.Text)
                Spacer(Modifier.height(4.dp))
                Text("Ações da B3 (PETR4, VALE3, ITUB4…), IBOV, DOLAR, EURO ou cripto (BTC, ETH, SOL, XRP, DOGE).",
                    color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                        if (adding.isEmpty()) Text("Ex: PETR4", color = Hub.Faint)
                        BasicTextField(adding, { adding = it.uppercase().trim() }, singleLine = true,
                            textStyle = TextStyle(color = Hub.Text, fontFamily = Mono), cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.width(8.dp))
                    SquareButton(Icons.Rounded.Add, "Adicionar") {
                        if (adding.isNotBlank() && adding !in watch) { watch = watch + adding; saveWatch(store, watch); sel = adding; adding = "" }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    watch.forEach { s ->
                        Row(
                            Modifier.clip(CircleShape).background(Color(0xFF232325)).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(s, color = Hub.Text, fontSize = 13.sp, fontFamily = Mono)
                            Icon(Icons.Rounded.Close, "Tirar", tint = Hub.Muted, modifier = Modifier.size(26.dp).clip(CircleShape)
                                .clickable { watch = watch - s; saveWatch(store, watch); if (sel == s) sel = watch.firstOrNull() ?: "BTC" }.padding(5.dp))
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Cotações: CoinGecko (cripto) e Yahoo Finance (bolsa e moedas), podem ter alguns minutos de atraso. Não é recomendação de investimento.",
                color = Hub.Faint, fontSize = 11.sp, lineHeight = 15.sp,
            )
        }
    }
}

private fun loadWatch(s: Store): List<String> {
    val raw = s.getString("mktWatch", "")
    if (raw.isBlank()) return listOf("BTC", "ETH", "IBOV", "DOLAR", "PETR4")
    val a = JSONArray(raw); return (0 until a.length()).map { a.getString(it) }
}
private fun saveWatch(s: Store, l: List<String>) = s.putString("mktWatch", JSONArray(l).toString())
private fun holding(s: Store, sym: String): Double = s.getString("mktHold_$sym", "0").replace(',', '.').toDoubleOrNull() ?: 0.0

/** Aparelho branco com tela preta e frase (referência do meio). */
@Composable
private fun DeviceCard(q: Quote, qty: Double) {
    val up = q.change >= 0
    Box(
        Modifier.fillMaxWidth().shadow(18.dp, RoundedCornerShape(40.dp)).clip(RoundedCornerShape(40.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFFF7F7F7), Color(0xFFDADADA)))).padding(14.dp),
    ) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF0E0E0F)).padding(18.dp)) {
            val text = buildAnnotatedString {
                val gray = SpanStyle(color = Color(0xFF8A8A8E))
                val white = SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)
                if (qty > 0) {
                    withStyle(gray) { append("Seu ") }; withStyle(white) { append(q.symbol) }
                    withStyle(gray) { append(" vale ") }; withStyle(white) { append("R$ " + brl(qty * q.price)) }
                } else {
                    withStyle(gray) { append("O ") }; withStyle(white) { append(q.name) }
                    withStyle(gray) { append(" está em ") }; withStyle(white) { append("R$ " + brl(q.price, if (q.price < 10) 4 else 2)) }
                }
                withStyle(gray) { append(if (up) " e subiu " else " e caiu ") }
                withStyle(SpanStyle(color = if (up) Hub.Green else Hub.Pink, fontWeight = FontWeight.Bold)) {
                    append((if (up) "↗ " else "↘ ") + brl(abs(q.change)) + "%")
                }
                withStyle(gray) { append(if (q.crypto) " nas últimas " else " hoje") }
                if (q.crypto) withStyle(white) { append("24 horas") }
                withStyle(gray) { append(".") }
            }
            Text(text, fontSize = 22.sp, lineHeight = 29.sp)
            Spacer(Modifier.height(14.dp))
            Spark(q.points, Modifier.fillMaxWidth().height(90.dp), dotted = false)
        }
    }
}

/** Gráfico simples com a bolinha no último ponto. */
@Composable
private fun Spark(pts: List<Double>, modifier: Modifier, dotted: Boolean) {
    Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        val mn = pts.min(); val mx = pts.max(); val span = (mx - mn).takeIf { it > 0 } ?: 1.0
        val off = pts.mapIndexed { i, v -> Offset(i / (pts.size - 1f) * size.width * 0.96f, (size.height * (1 - (v - mn) / span)).toFloat() * 0.9f + size.height * 0.05f) }
        if (dotted) {
            off.forEachIndexed { i, p -> if (i % 2 == 0) drawCircle(Color.White.copy(alpha = 0.8f), 2f, p) }
        } else {
            val path = Path().apply { moveTo(off[0].x, off[0].y); off.drop(1).forEach { lineTo(it.x, it.y) } }
            drawPath(path, Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.25f), Color.White)), style = Stroke(2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawCircle(Color.White, 6f, off.last())
    }
}

/** Letreiro de LED preto (referência da esquerda). */
@Composable
private fun LedCard(q: Quote, qty: Double, onClick: () -> Unit) {
    val up = q.change >= 0
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF1C1C1E)).padding(6.dp)
            .clip(RoundedCornerShape(26.dp)).background(Color(0xFF070708)).clickable(onClick = onClick).padding(16.dp),
    ) {
        DotText(q.symbol, 4.dp)
        Spacer(Modifier.height(12.dp))
        Text(if (qty > 0) "Saldo" else "Preço", color = Hub.Muted, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            DotText(if (qty > 0) brl(qty * q.price) else brl(q.price, if (q.price < 10) 4 else 2), 3.4.dp)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (q.crypto) "Variação 24h" else "Variação hoje", color = Hub.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            DotText((if (up) "+" else "-") + brl(abs(q.change)) + "%", 2.6.dp, if (up) Hub.Green else Hub.Pink)
        }
        Spacer(Modifier.height(10.dp))
        Spark(q.points, Modifier.fillMaxWidth().height(46.dp), dotted = true)
    }
}

@Composable
private fun HoldingCard(store: Store, sym: String, onChange: () -> Unit) {
    var v by remember(sym) { mutableStateOf(store.getString("mktHold_$sym", "")) }
    GlassCard(radius = 26.dp, padding = 16.dp) {
        Label("Quanto você tem de $sym", Hub.Text)
        Spacer(Modifier.height(4.dp))
        Text("Opcional: com isso o app mostra quanto vale o que você tem. Fica só no celular.", color = Hub.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (v.isEmpty()) Text("Ex: 0,0015", color = Hub.Faint)
            BasicTextField(
                v, { v = it; store.putString("mktHold_$sym", it); onChange() }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = TextStyle(color = Hub.Text, fontFamily = Mono), cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
