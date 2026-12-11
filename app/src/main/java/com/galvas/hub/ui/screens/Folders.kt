package com.galvas.hub.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.galvas.hub.data.Store
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ===================== Dados das pastas =====================

data class FolderItem(val uri: String, val name: String, val mime: String)
data class UserFolder(val id: Long, val name: String, val color: Int, val created: Long, val items: List<FolderItem>)

class FoldersState(private val store: Store) {
    val list = mutableStateListOf<UserFolder>().apply { addAll(load()) }

    private fun load(): List<UserFolder> {
        val a = JSONArray(store.getString("folders", "[]"))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val it = o.getJSONArray("items")
            UserFolder(
                o.getLong("id"), o.getString("name"), o.getInt("color"), o.optLong("created", 0),
                (0 until it.length()).map { j ->
                    val x = it.getJSONObject(j)
                    FolderItem(x.getString("uri"), x.getString("name"), x.optString("mime", ""))
                },
            )
        }
    }

    private fun save() {
        val a = JSONArray()
        list.forEach { f ->
            a.put(
                JSONObject().put("id", f.id).put("name", f.name).put("color", f.color).put("created", f.created)
                    .put("items", JSONArray().apply {
                        f.items.forEach { put(JSONObject().put("uri", it.uri).put("name", it.name).put("mime", it.mime)) }
                    }),
            )
        }
        store.putString("folders", a.toString())
    }

    fun create(name: String, color: Int) {
        if (name.isBlank()) return
        list.add(0, UserFolder(System.currentTimeMillis(), name.trim(), color, System.currentTimeMillis(), emptyList()))
        save()
    }

    fun delete(id: Long) { list.removeAll { it.id == id }; save() }

    fun addItems(id: Long, items: List<FolderItem>) {
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        val f = list[i]
        list[i] = f.copy(items = items.filter { n -> f.items.none { it.uri == n.uri } } + f.items)
        save()
    }

    fun removeItem(id: Long, uri: String) {
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        list[i] = list[i].copy(items = list[i].items.filterNot { it.uri == uri })
        save()
    }
}

private fun describe(ctx: Context, uri: Uri): FolderItem {
    var name = uri.lastPathSegment ?: "arquivo"
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let { name = it }
        }
    }
    return FolderItem(uri.toString(), name, ctx.contentResolver.getType(uri) ?: "")
}

private fun openItem(ctx: Context, item: FolderItem) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(item.uri), item.mime.ifBlank { "*/*" })
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
    } catch (_: SecurityException) {
    }
}

private fun folderGradient(c: Color) = Brush.linearGradient(listOf(c, c.copy(alpha = 0.55f), Color(0xFF1B2A44)))

// ===================== Linha de pastas (na galeria) =====================

@Composable
fun UserFoldersRow(state: FoldersState, onOpen: (Long) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    Column {
        Label("Minhas pastas", Hub.Text, Modifier.padding(bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GlassFolder(
                    title = "Nova pasta", subtitle = "arquivos e fotos", light = true,
                    buttonIcon = Icons.Rounded.Add, onButton = { creating = true }, onClick = { creating = true },
                    modifier = Modifier.size(width = 150.dp, height = 124.dp),
                ) {
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Hub.Purple, Hub.Blue, Hub.Pink))))
                }
            }
            items(state.list, key = { it.id }) { f ->
                val firstImage = f.items.firstOrNull { it.mime.startsWith("image") }
                GlassFolder(
                    title = f.name,
                    subtitle = "${f.items.size} itens · " + Instant.ofEpochMilli(f.created).atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("EEE dd MMM", Locale("pt", "BR"))).replace(".", ""),
                    buttonIcon = Icons.Rounded.MoreHoriz, onButton = { onOpen(f.id) }, onClick = { onOpen(f.id) },
                    modifier = Modifier.size(width = 150.dp, height = 124.dp),
                ) {
                    if (firstImage != null) {
                        AsyncImage(model = Uri.parse(firstImage.uri), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Box(Modifier.fillMaxSize().background(folderGradient(Color(f.color))))
                    }
                }
            }
        }
    }
    if (creating) NewFolderDialog(onCreate = { n, c -> state.create(n, c); creating = false }, onClose = { creating = false })
}

@Composable
private fun NewFolderDialog(onCreate: (String, Int) -> Unit, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(0) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color(0xFF121213))
                .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(30.dp)).padding(20.dp),
        ) {
            Text("Nova pasta", color = Hub.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (name.isEmpty()) Text("Nome (ex: Documentos, SENAI, Fotos da moto)", color = Hub.Faint, fontSize = 14.sp)
                BasicTextField(name, { name = it }, singleLine = true, textStyle = TextStyle(color = Hub.Text, fontSize = 15.sp),
                    cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Hub.Accents.forEachIndexed { i, c ->
                    Box(
                        Modifier.size(if (i == color) 30.dp else 24.dp).clip(CircleShape).background(c)
                            .border(2.dp, if (i == color) Color.White else Color.Transparent, CircleShape)
                            .clickable { color = i },
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Cancelar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { onClose() }
                PillButton("Criar", Color.White, Color.Black, Modifier.weight(1f)) { onCreate(name, Hub.Accents[color].toArgb()) }
            }
        }
    }
}

// ===================== Dentro da pasta =====================

@Composable
fun FolderDetail(state: FoldersState, id: Long, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val folder = state.list.firstOrNull { it.id == id } ?: run { onClose(); return }
    var confirmDelete by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val items = uris.map { u ->
            // mantém o acesso ao arquivo mesmo depois de reiniciar o celular
            runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            describe(ctx, u)
        }
        if (items.isNotEmpty()) state.addItems(id, items)
    }

    Box(Modifier.fillMaxSize().background(Hub.Bg)) {
        Box(Modifier.fillMaxWidth().height(260.dp).background(Brush.verticalGradient(listOf(Color(folder.color).copy(alpha = 0.35f), Color.Transparent))))
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 130.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                    SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onClose() }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Label("${folder.items.size} itens")
                        Text(folder.name, color = Hub.Text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SquareButton(Icons.Rounded.Delete, "Apagar pasta") { confirmDelete = true }
                    Spacer(Modifier.width(8.dp))
                    SquareButton(Icons.Rounded.Add, "Adicionar") { pick.launch(arrayOf("*/*")) }
                }
            }
            if (confirmDelete) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    GlassCard(glow = Hub.Pink) {
                        Text("Apagar a pasta \"${folder.name}\"? Os arquivos originais continuam no celular.", color = Hub.Text, fontSize = 14.sp)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Cancelar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) { confirmDelete = false }
                            PillButton("Apagar", Hub.Pink, Color.White, Modifier.weight(1f)) { state.delete(id); onClose() }
                        }
                    }
                }
            }
            if (folder.items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Empty("Pasta vazia. Toque no + para adicionar fotos, PDFs, documentos ou qualquer arquivo.")
                }
            }
            items(folder.items, key = { it.uri }) { item ->
                Box(
                    Modifier.aspectRatio(0.85f).clip(RoundedCornerShape(18.dp)).background(Color(0xFF18181A))
                        .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(18.dp))
                        .clickable { openItem(ctx, item) },
                ) {
                    if (item.mime.startsWith("image")) {
                        AsyncImage(model = Uri.parse(item.uri), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Column(Modifier.fillMaxSize().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(
                                when {
                                    item.mime.contains("pdf") -> Icons.Rounded.PictureAsPdf
                                    item.mime.startsWith("video") -> Icons.Rounded.Movie
                                    item.mime.startsWith("audio") -> Icons.Rounded.MusicNote
                                    else -> Icons.Rounded.Description
                                },
                                null, tint = Color(folder.color), modifier = Modifier.size(34.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(item.name, color = Hub.Text, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                    Icon(
                        Icons.Rounded.Close, "Tirar da pasta", tint = Color.White,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape)
                            .background(Color(0x99000000)).clickable { state.removeItem(id, item.uri) }.padding(4.dp),
                    )
                }
            }
        }
    }
}
