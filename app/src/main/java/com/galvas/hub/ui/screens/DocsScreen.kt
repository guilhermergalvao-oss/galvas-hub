package com.galvas.hub.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.galvas.hub.data.Store
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.voice.Ai
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Uma página do documento: imagem (miniatura) ou PDF. [mime]/[b64] vão para a IA. */
private class DocPage(val mime: String, val b64: String, val thumb: ImageBitmap?, val label: String)

/** Lê uma foto, deixa com no máximo 1600 px e vira JPEG (fica leve para mandar para a IA). */
private fun loadImage(ctx: Context, uri: Uri): DocPage? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 3200) sample *= 2
    val raw = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?: return@runCatching null
    val scale = 1600f / maxOf(raw.width, raw.height)
    val bmp = if (scale < 1f) Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true) else raw
    val out = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
    val th = Bitmap.createScaledBitmap(bmp, 160, (160f * bmp.height / bmp.width).toInt().coerceAtLeast(1), true)
    DocPage("image/jpeg", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP), th.asImageBitmap(), "Foto")
}.getOrNull()

private fun loadPdf(ctx: Context, uri: Uri): DocPage? = runCatching {
    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
    if (bytes.size > 15 * 1024 * 1024) return@runCatching null
    val name = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "documento.pdf"
    DocPage("application/pdf", Base64.encodeToString(bytes, Base64.NO_WRAP), null, name)
}.getOrNull()

@Composable
fun DocsScreen(onBack: () -> Unit, onExam: () -> Unit = {}) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val scope = rememberCoroutineScope()
    val pages = remember { mutableStateListOf<DocPage>() }
    val chat = remember { mutableStateListOf<Pair<String, String>>() } // pergunta, resposta
    var busy by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    fun addPages(list: List<DocPage?>) {
        val ok = list.filterNotNull()
        pages.addAll(ok); if (ok.isNotEmpty()) chat.clear()
        note = if (ok.size < list.size) "Algum arquivo não abriu (PDF até 15 MB)." else null
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = photoUri
        if (ok && u != null) scope.launch { addPages(listOf(withContext(Dispatchers.IO) { loadImage(ctx, u) })) }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) scope.launch { addPages(withContext(Dispatchers.IO) { uris.map { loadImage(ctx, it) } }) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { addPages(listOf(withContext(Dispatchers.IO) { loadPdf(ctx, uri) })) }
    }

    fun ask(q: String) {
        if (pages.isEmpty() || busy || q.isBlank()) return
        busy = true
        scope.launch {
            val a = Ai.askDoc(store, pages.map { it.mime to it.b64 }, q, chat.toList())
            chat.add(q to a); busy = false
        }
    }

    /** Modo prova: a IA cria um banco de perguntas e o app te testa um pouco todo dia. */
    fun makeExam() {
        if (pages.isEmpty() || busy) return
        busy = true; note = "Criando as perguntas do Modo prova… (pode levar 1 minuto)"
        scope.launch {
            val err = com.galvas.hub.system.Exam.create(ctx, pages.map { it.mime to it.b64 }, null)
            busy = false
            if (err == null) { note = null; onExam() } else note = err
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
                    Label("Apostila, manual, prova")
                    Text("Leitor de documentos", color = Hub.Text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
                if (pages.isNotEmpty()) SquareButton(Icons.Rounded.DeleteOutline, "Começar de novo") { pages.clear(); chat.clear() }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SourceButton(Icons.Rounded.PhotoCamera, "Tirar foto", Modifier.weight(1f)) {
                    val dir = File(ctx.cacheDir, "docs").apply { mkdirs() }
                    val f = File(dir, "pagina-${System.currentTimeMillis()}.jpg")
                    val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                    photoUri = u; camera.launch(u)
                }
                SourceButton(Icons.Rounded.PhotoLibrary, "Fotos", Modifier.weight(1f)) {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                SourceButton(Icons.Rounded.PictureAsPdf, "PDF", Modifier.weight(1f)) { pdf.launch(arrayOf("application/pdf")) }
            }
        }
        note?.let { n -> item { Text(n, color = if (n.startsWith("Criando")) Hub.Blue else Hub.Pink, fontSize = 12.sp) } }
        if (pages.isEmpty()) item {
            Empty("Tire foto das páginas (pode ser várias) ou escolha um PDF. Depois peça um resumo ou pergunte o que quiser sobre o conteúdo.")
        } else {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pages.forEachIndexed { i, p ->
                        Box(Modifier.size(70.dp, 92.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C1C1E)), contentAlignment = Alignment.Center) {
                            if (p.thumb != null) Image(p.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.PictureAsPdf, null, tint = Hub.Pink)
                                Text(p.label, color = Hub.Muted, fontSize = 9.sp, maxLines = 2, modifier = Modifier.padding(4.dp))
                            }
                            Text("${i + 1}", color = Color.White, fontSize = 10.sp, modifier = Modifier.align(Alignment.TopStart)
                                .padding(4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                    }
                }
            }
            if (chat.isEmpty()) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    Text("📝 Modo prova", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(CircleShape)
                        .background(Hub.Blue).clickable { makeExam() }.padding(horizontal = 14.dp, vertical = 9.dp))
                    listOf(
                        "Resumir" to "Faça um resumo do documento em tópicos curtos.",
                        "Explicar fácil" to "Explique esse conteúdo de um jeito bem fácil, como para um amigo.",
                        "Perguntas de prova" to "Crie 5 perguntas de prova sobre esse conteúdo, com as respostas no final.",
                        "Passo a passo" to "Se tiver algum procedimento (manutenção, montagem, cálculo), liste o passo a passo.",
                    ).forEach { (l, q) ->
                        Text(l, color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(CircleShape)
                            .background(Color.White).clickable { ask(q) }.padding(horizontal = 14.dp, vertical = 9.dp))
                    }
                }
            }
            items(chat) { (q, a) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(q, color = Hub.Text, fontSize = 14.sp, modifier = Modifier.align(Alignment.End).widthIn(max = 300.dp)
                        .clip(RoundedCornerShape(18.dp)).background(Color(0xFF232325)).padding(12.dp))
                    Text(a, color = Hub.Text, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp)).background(Color(0xFF121214)).padding(16.dp))
                }
            }
            if (busy) item { Text("Lendo o documento…", color = Hub.Muted, fontSize = 14.sp) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 13.dp)) {
                        if (question.isEmpty()) Text("Pergunte algo sobre o documento", color = Hub.Faint, fontSize = 14.sp)
                        BasicTextField(question, { question = it }, textStyle = TextStyle(color = Hub.Text, fontSize = 15.sp),
                            cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.width(8.dp))
                    SquareButton(Icons.Rounded.Send, "Perguntar") { ask(question); question = "" }
                }
            }
        }
    }
}

@Composable
private fun SourceButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF161618)).clickable(onClick = onClick).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = Hub.Blue, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, color = Hub.Text, fontSize = 13.sp)
    }
}
