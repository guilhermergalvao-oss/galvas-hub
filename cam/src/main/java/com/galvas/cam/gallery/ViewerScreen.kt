package com.galvas.cam.gallery

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.galvas.cam.media.Jobs
import com.galvas.cam.media.Library
import com.galvas.cam.media.Media
import com.galvas.cam.media.Photos
import com.galvas.cam.post.share
import com.galvas.cam.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ViewerScreen(start: Uri, filter: Filter, onBack: () -> Unit, create: (List<Uri>) -> Unit) {
    val ctx = LocalContext.current
    val items = Library.items.filter(filter::ok)
    if (items.isEmpty()) { LaunchedEffect(Unit) { onBack() }; return }
    val pager = rememberPagerState(items.indexOfFirst { it.uri == start }.coerceAtLeast(0)) { items.size }
    val m = items[pager.currentPage.coerceIn(0, items.lastIndex)]
    var before by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Media?>(null) }
    val delete = rememberDeleter { }
    val original = remember(m.uri) { if (m.video) null else Library.original(ctx, m) }
    LaunchedEffect(pager.currentPage) { zoomed = false; before = false }

    editing?.let { e -> TurboEditor(e) { editing = null }; return }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        TopBar(if (m.isPost) "Post" else if (m.video) "Vídeo" else "Foto", onBack) {
            RoundButton(CamIcons.Share, "Compartilhar", { share(ctx, listOf(m.uri), if (m.video) "video/mp4" else "image/jpeg") }, bg = Color.Transparent)
            RoundButton(CamIcons.Delete, "Apagar", { delete(listOf(m)) }, bg = Color.Transparent)
        }
        HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = !zoomed, key = { items.getOrNull(it)?.uri?.toString() ?: it }) { i ->
            val item = items.getOrNull(i) ?: return@HorizontalPager
            if (item.video) VideoBox(item.uri, i == pager.currentPage)
            else ZoomImage(if (before && i == pager.currentPage && original != null) original else item.uri) { if (i == pager.currentPage) zoomed = it }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            if (m.video) Pill(if (Jobs.video) "Melhorando: ${(Jobs.videoProgress * 100).toInt()}%" else "Melhorar vídeo", { Jobs.video(ctx, m.uri) }, icon = CamIcons.Turbo, enabled = !Jobs.video && !m.isTurbo)
            else {
                if (original != null) Pill(if (before) "Ver com Turbo" else "Ver antes", { before = !before }, icon = CamIcons.Show, on = before)
                else if (!m.isPost) Pill("Melhorar", { editing = m }, icon = CamIcons.Turbo)
                if (!m.isPost) Pill("Criar post", { create(listOf(m.uri)) }, icon = CamIcons.Create, filled = true)
            }
        }
    }
}

@Composable
private fun ZoomImage(model: Any, onZoom: (Boolean) -> Unit) {
    var k by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (k > 1f) { k = 1f; off = Offset.Zero } else k = 2.5f; onZoom(k > 1f) }) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        // com um dedo e sem zoom, deixa passar para a próxima foto
                        if (k > 1f || e.changes.count { it.pressed } > 1) {
                            k = (k * e.calculateZoom()).coerceIn(1f, 6f)
                            val mx = size.width * (k - 1) / 2; val my = size.height * (k - 1) / 2
                            val p = off + e.calculatePan()
                            off = Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
                            onZoom(k > 1.02f)
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            },
    ) {
        AsyncImage(model, "Foto", Modifier.fillMaxSize().graphicsLayer { scaleX = k; scaleY = k; translationX = off.x; translationY = off.y }, contentScale = ContentScale.Fit)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoBox(uri: Uri, active: Boolean) {
    val ctx = LocalContext.current
    if (!active) { AsyncImage(uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit); return }
    val player = remember(uri) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(uri)); prepare(); playWhenReady = true } }
    DisposableEffect(player) { onDispose { player.release() } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { player.pause() }
    AndroidView({ PlayerView(it).apply { setShowNextButton(false); setShowPreviousButton(false) } }, Modifier.fillMaxSize(), update = { it.player = player })
}

/** Turbo na mão: arraste sobre a foto para comparar antes e depois, e escolha a força. */
@Composable
private fun TurboEditor(m: Media, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var src by remember { mutableStateOf<Bitmap?>(null) }
    var out by remember { mutableStateOf<Bitmap?>(null) }
    var force by remember { mutableFloatStateOf(1f) }
    var split by remember { mutableFloatStateOf(0.5f) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    BackHandler { if (!saving) close() }
    LaunchedEffect(m.uri) { src = withContext(Dispatchers.IO) { Photos.load(ctx, m.uri, 1280) }; failed = src == null }
    LaunchedEffect(src, force) { src?.let { out = Photos.enhance(it, force) } }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        TopBar("Turbo", { if (!saving) close() }) {
            Pill(if (saving) "Salvando" else "Salvar cópia", {
                saving = true
                scope.launch {
                    val uri = try {
                        withContext(Dispatchers.IO) { Photos.load(ctx, m.uri, 4080) }?.let { b ->
                            val e = Photos.enhance(b, force); b.recycle()
                            withContext(Dispatchers.IO) { Library.saveBitmap(ctx, e, "IMG_TURBO_${Library.stamp()}") }.also { e.recycle() }
                        }
                    } catch (e: OutOfMemoryError) { null }
                    saving = false
                    Toast.makeText(ctx, if (uri != null) "Cópia salva na galeria" else "Não consegui salvar. Veja o espaço livre do celular.", Toast.LENGTH_LONG).show()
                    if (uri != null) { Library.refresh(ctx); close() }
                }
            }, filled = true, enabled = out != null && !saving)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            val a = src; val b = out
            if (a == null || b == null) { if (failed) Text("Não consegui abrir esta foto.") else CircularProgressIndicator(color = Cam.Sun) }
            else {
                val ar = a.width.toFloat() / a.height; val w = minOf(maxWidth, maxHeight * ar)
                val ia = remember(a) { a.asImageBitmap() }; val ib = remember(b) { b.asImageBitmap() }
                Box(
                    Modifier.size(w, w / ar).semantics { contentDescription = "Antes à esquerda, depois à direita" }
                        .pointerInput(Unit) { detectDragGestures { c, _ -> split = (c.position.x / size.width).coerceIn(0f, 1f) } },
                ) {
                    Image(ia, null, Modifier.fillMaxSize())
                    Image(ib, null, Modifier.fillMaxSize().drawWithContent {
                        val x = size.width * split
                        clipRect(left = x) { this@drawWithContent.drawContent() }
                        drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                        drawCircle(Color.White, 14.dp.toPx(), Offset(x, size.height / 2))
                    })
                    Text("Antes", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
                    Text("Depois", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            listOf("Leve" to 0.55f, "Normal" to 1f, "Forte" to 1.4f).forEach { (n, v) -> Pill(n, { force = v }, Modifier.weight(1f), on = force == v, enabled = !saving) }
        }
    }
}
