package com.galvas.cam.gallery

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.galvas.cam.media.Jobs
import com.galvas.cam.media.Library
import com.galvas.cam.media.Media
import com.galvas.cam.post.share
import com.galvas.cam.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Filter(val label: String) {
    All("Tudo"), Photos("Fotos"), Videos("Vídeos"), Posts("Posts");
    fun ok(m: Media) = when (this) { All -> true; Photos -> !m.video && !m.isPost; Videos -> m.video; Posts -> m.isPost }
}

/** Apaga pedindo confirmação; se a foto veio de uma instalação antiga, quem confirma é o Android. */
@Composable
fun rememberDeleter(onDone: () -> Unit): (List<Media>) -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf<List<Media>?>(null) }
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) scope.launch { Library.refresh(ctx); onDone() }
    }
    asking?.let { list ->
        AlertDialog(
            { asking = null }, containerColor = Cam.Panel,
            title = { Text(if (list.size == 1) "Apagar este item?" else "Apagar ${list.size} itens?") },
            text = { Text("Ele some também da galeria do celular. Não dá para desfazer.".let { if (list.size == 1) it else it.replace("Ele some", "Eles somem") }, color = Cam.Muted) },
            confirmButton = {
                TextButton({
                    asking = null
                    scope.launch {
                        val left = withContext(Dispatchers.IO) { list.filter { m -> runCatching { ctx.contentResolver.delete(m.uri, null, null) }.getOrDefault(0) == 0 } }
                        if (left.isNotEmpty() && Build.VERSION.SDK_INT >= 30)
                            system.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(ctx.contentResolver, left.map { it.uri }).intentSender).build())
                        else { Library.refresh(ctx); onDone() }
                    }
                }) { Text("Apagar", color = Cam.Red) }
            },
            dismissButton = { TextButton({ asking = null }) { Text("Cancelar", color = Cam.Text) } },
        )
    }
    return { asking = it }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(onBack: () -> Unit, open: (Media, Filter) -> Unit, create: (List<Uri>) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    var picked by remember { mutableStateOf<Set<Uri>>(emptySet()) }
    val delete = rememberDeleter { picked = emptySet() }
    val items = Library.items.filter(filter::ok)
    LaunchedEffect(Unit) { Library.refresh(ctx) }
    BackHandler(picked.isNotEmpty()) { picked = emptySet() }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { scope.launch { Library.refresh(ctx) } }

    Box(Modifier.fillMaxSize().background(Cam.Bg)) {
        Column(Modifier.fillMaxSize()) {
            if (picked.isEmpty()) TopBar("Galeria", onBack)
            else TopBar(if (picked.size == 1) "1 escolhida" else "${picked.size} escolhidas", { picked = emptySet() }) {
                val chosen = Library.items.filter { it.uri in picked }
                RoundButton(CamIcons.Share, "Compartilhar", { share(ctx, chosen.map { it.uri }, if (chosen.all { it.video }) "video/*" else if (chosen.none { it.video }) "image/*" else "*/*") }, bg = Color.Transparent)
                RoundButton(CamIcons.Delete, "Apagar", { delete(chosen) }, bg = Color.Transparent)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                Filter.entries.forEach { f -> Pill(f.label, { filter = f }, on = f == filter) }
            }
            if (Jobs.video) LinearProgressIndicator({ Jobs.videoProgress }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), color = Cam.Sun, trackColor = Cam.Line)
            if (items.isEmpty() && Library.loaded) Column(Modifier.fillMaxSize().padding(36.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(when (filter) { Filter.Videos -> "Nenhum vídeo ainda"; Filter.Posts -> "Nenhum post ainda"; else -> "Nenhuma foto ainda" }, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(8.dp))
                Text(if (filter == Filter.Posts) "Toque em Criar post e escolha algumas fotos." else "O que você fizer com a câmera do app aparece aqui.", color = Cam.Muted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                // depois de reinstalar, o Android só mostra as fotos antigas com permissão
                if (filter != Filter.Posts) Pill("Procurar fotos de antes", {
                    perms.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE))
                })
            } else LazyVerticalGrid(
                GridCells.Fixed(3), Modifier.weight(1f), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items.groupBy { day(it.date) }.forEach { (d, list) ->
                    item(key = d, span = { GridItemSpan(maxLineSpan) }) { Text(d, color = Cam.Muted, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, top = 14.dp, bottom = 6.dp)) }
                    items(list, key = { it.uri.toString() }) { m ->
                        val on = m.uri in picked
                        Box(
                            Modifier.aspectRatio(3f / 4f).clip(RoundedCornerShape(8.dp)).background(Cam.Panel)
                                .combinedClickable(onLongClickLabel = "Escolher", onLongClick = { picked = picked + m.uri }) { if (picked.isEmpty()) open(m, filter) else picked = if (on) picked - m.uri else picked + m.uri }
                                .semantics { contentDescription = (if (m.video) "Vídeo" else if (m.isPost) "Post" else "Foto") + if (on) ", escolhida" else "" },
                        ) {
                            AsyncImage(m.uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            if (m.video) Text("%d:%02d".format(m.durationMs / 60000, m.durationMs / 1000 % 60), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Cam.Glass).padding(horizontal = 6.dp, vertical = 2.dp))
                            if (m.isTurbo) Icon(CamIcons.Turbo, "Com Turbo", tint = Cam.Sun, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(16.dp))
                            if (on) Box(Modifier.fillMaxSize().background(Color(0x66000000)).border(3.dp, Cam.Sun, RoundedCornerShape(8.dp))) {
                                Icon(CamIcons.Check, null, tint = Color.Black, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Cam.Sun).padding(3.dp).size(18.dp))
                            }
                        }
                    }
                }
            }
        }
        val usable = Library.items.filter { it.uri in picked && !it.video }.map { it.uri }
        Pill(
            if (usable.isEmpty()) "Criar post" else "Criar post com ${usable.size}", { create(usable) },
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp).height(56.dp), icon = CamIcons.Create, filled = true,
        )
    }
}

private fun day(sec: Long): String = if (DateUtils.isToday(sec * 1000)) "Hoje" else if (DateUtils.isToday(sec * 1000 + DateUtils.DAY_IN_MILLIS)) "Ontem"
else SimpleDateFormat("d 'de' MMMM 'de' yyyy", Locale("pt", "BR")).format(Date(sec * 1000))
