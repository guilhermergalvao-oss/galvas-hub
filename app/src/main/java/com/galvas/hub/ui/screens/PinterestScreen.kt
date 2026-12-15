package com.galvas.hub.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.galvas.hub.data.Store
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class PinBoard(val id: String, val name: String)
data class Pin(val id: String, val title: String, val image: String, val ratio: Float)

private suspend fun pinGet(token: String, path: String): JSONObject = withContext(Dispatchers.IO) {
    val c = (URL("https://api.pinterest.com/v5/$path").openConnection() as HttpURLConnection).apply {
        setRequestProperty("Authorization", "Bearer $token"); connectTimeout = 8000; readTimeout = 10000
    }
    val code = c.responseCode
    val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}"
    c.disconnect()
    if (code !in 200..299) throw RuntimeException(if (code == 401) "token" else "HTTP $code")
    JSONObject(body)
}

private fun parsePins(o: JSONObject): List<Pin> {
    val a = o.optJSONArray("items") ?: return emptyList()
    return (0 until a.length()).mapNotNull { i ->
        val p = a.getJSONObject(i)
        val imgs = p.optJSONObject("media")?.optJSONObject("images") ?: return@mapNotNull null
        val img = imgs.optJSONObject("600x") ?: imgs.optJSONObject("400x300") ?: imgs.optJSONObject("originals") ?: return@mapNotNull null
        val w = img.optDouble("width", 1.0); val h = img.optDouble("height", 1.0)
        Pin(p.getString("id"), p.optString("title"), img.getString("url"), (w / h).toFloat().coerceIn(0.4f, 2f))
    }
}

/**
 * Pinterest dentro do Galvas Hub. A Pinterest não deixa apps pessoais entrarem com login e senha,
 * então você cria um "token de acesso" grátis no site de desenvolvedores e cola aqui (uma vez só).
 */
/**
 * Pinterest no app. Sem token (o Pinterest não aprovou apps pessoais), abre o próprio site do Pinterest
 * dentro do Galvas Hub: você entra na conta uma vez e ele fica conectado.
 */
@Composable
fun PinterestScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val hasToken = remember { Store(ctx).getString("pinToken", "").isNotBlank() }
    if (hasToken) PinterestApiScreen(onBack) else PinterestWebScreen(onBack)
}

@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PinterestWebScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var web by remember { mutableStateOf<android.webkit.WebView?>(null) }
    var canBack by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    val user = store.getString("pinUser", "grodriguesquintinogalvo")
    androidx.activity.compose.BackHandler { if (canBack) web?.goBack() else onBack() }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = 110.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SquareButton(Icons.Rounded.ArrowBack, "Voltar") { if (canBack) web?.goBack() else onBack() }
            Spacer(Modifier.width(12.dp))
            Text("Pinterest", color = Hub.Text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            listOf(
                Icons.Rounded.Home to "https://br.pinterest.com/",
                Icons.Rounded.Dashboard to "https://br.pinterest.com/$user/_saved/",
            ).forEach { (ic, url) ->
                Spacer(Modifier.width(8.dp))
                SquareButton(ic, "Abrir") { web?.loadUrl(url) }
            }
        }
        if (loading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Color(0xFFE60023))
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { c ->
                android.webkit.WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    android.webkit.CookieManager.getInstance().setAcceptCookie(true)
                    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: android.webkit.WebView, r: android.webkit.WebResourceRequest): Boolean {
                            val u = r.url
                            // links do Pinterest ficam aqui dentro; o resto abre no navegador
                            if (u.host?.contains("pinterest") == true || u.host?.contains("accounts.google") == true) return false
                            runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, u).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            return true
                        }
                        override fun onPageStarted(v: android.webkit.WebView, url: String?, f: android.graphics.Bitmap?) { loading = true }
                        override fun onPageFinished(v: android.webkit.WebView, url: String?) {
                            loading = false; canBack = v.canGoBack()
                            android.webkit.CookieManager.getInstance().flush()
                        }
                    }
                    loadUrl("https://br.pinterest.com/$user/_saved/")
                    web = this
                }
            },
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)),
        )
    }
}

@Composable
private fun PinterestApiScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var token by remember { mutableStateOf(store.getString("pinToken", "")) }
    var input by remember { mutableStateOf("") }
    var boards by remember { mutableStateOf<List<PinBoard>>(emptyList()) }
    var board by remember { mutableStateOf<String?>(null) }
    var pins by remember { mutableStateOf<List<Pin>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(token, board) {
        if (token.isBlank()) return@LaunchedEffect
        loading = true; error = null
        runCatching {
            if (boards.isEmpty()) {
                val b = pinGet(token, "boards?page_size=50").optJSONArray("items")
                boards = (0 until (b?.length() ?: 0)).map { b!!.getJSONObject(it).let { o -> PinBoard(o.getString("id"), o.getString("name")) } }
            }
            pins = parsePins(pinGet(token, if (board == null) "pins?page_size=50" else "boards/$board/pins?page_size=50"))
            // o lembrete da Home some quando a conta está ligada
            store.putString("pinAuthorized", "1")
        }.onFailure {
            error = if (it.message == "token") "O token expirou ou está errado. Gere outro e cole aqui." else "Não consegui falar com o Pinterest agora."
            if (it.message == "token") { token = ""; store.putString("pinToken", "") }
        }
        loading = false
    }

    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Fixed(2),
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 130.dp),
        verticalItemSpacing = 10.dp, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = StaggeredGridItemSpan.FullLine) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Label(if (token.isBlank()) "Ligar sua conta" else "Seus pins")
                    Text("Pinterest", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
                if (token.isNotBlank()) SquareButton(Icons.Rounded.Logout, "Desligar conta") {
                    token = ""; store.putString("pinToken", ""); boards = emptyList(); pins = emptyList(); board = null
                }
            }
        }
        error?.let { e -> item(span = StaggeredGridItemSpan.FullLine) { Text(e, color = Hub.Pink, fontSize = 13.sp, modifier = Modifier.padding(4.dp)) } }

        if (token.isBlank()) {
            item(span = StaggeredGridItemSpan.FullLine) {
                GlassCard(radius = 28.dp, padding = 18.dp) {
                    Text("Autorizar o Pinterest (uma vez só)", color = Hub.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    listOf(
                        "Toque em \"Abrir site\" e entre com a sua conta do Pinterest.",
                        "Clique em \"Connect app\" / \"Criar app\" e dê um nome qualquer (ex.: Galvas Hub).",
                        "Dentro do app criado, gere um \"Access token\" marcando: boards:read e pins:read.",
                        "Copie o token e cole aqui embaixo.",
                    ).forEachIndexed { i, s ->
                        Row(Modifier.padding(vertical = 4.dp)) {
                            Text("${i + 1}", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.size(22.dp).clip(CircleShape).background(Color.White).wrapContentSize())
                            Spacer(Modifier.width(10.dp))
                            Text(s, color = Hub.Muted, fontSize = 14.sp, lineHeight = 19.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    PillButton("Abrir site", Color(0xFFE60023), Color.White, Modifier.fillMaxWidth()) {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.pinterest.com/apps/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                            if (input.isEmpty()) Text("Cole o token aqui", color = Hub.Faint)
                            BasicTextField(input, { input = it.trim() }, singleLine = true, textStyle = TextStyle(color = Hub.Text, fontSize = 13.sp),
                                cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
                        }
                        Spacer(Modifier.width(8.dp))
                        SquareButton(Icons.Rounded.Check, "Salvar") {
                            if (input.length > 10) { store.putString("pinToken", input); token = input; input = "" }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("O token fica guardado só no seu celular.", color = Hub.Faint, fontSize = 11.sp)
                }
            }
        } else {
            item(span = StaggeredGridItemSpan.FullLine) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(null to "Todos") + boards.map { it.id to it.name }).forEach { (id, n) ->
                        val on = board == id
                        Text(n, color = if (on) Color.Black else Hub.Text, fontSize = 13.sp, modifier = Modifier.clip(CircleShape)
                            .background(if (on) Color.White else Color(0xFF1C1C1E)).clickable { board = id }.padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                }
            }
            if (loading && pins.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) { Text("Carregando…", color = Hub.Muted) }
            items(pins, key = { it.id }) { p ->
                AsyncImage(
                    p.image, p.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(p.ratio).clip(RoundedCornerShape(18.dp)).background(Color(0xFF1C1C1E))
                        .clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.pinterest.com/pin/${p.id}/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                )
            }
        }
    }
}
