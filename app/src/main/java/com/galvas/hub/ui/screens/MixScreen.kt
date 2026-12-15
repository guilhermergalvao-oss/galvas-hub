package com.galvas.hub.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.galvas.hub.system.MediaHub
import com.galvas.hub.system.MediaState
import com.galvas.hub.system.Mix
import com.galvas.hub.system.Music
import com.galvas.hub.system.Track
import com.galvas.hub.system.coverPalette
import com.galvas.hub.ui.theme.Hub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Card de entrada do Mix na aba de música: mostra umas capas empilhadas. */
@Composable
fun MixEntry(accent: Color, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val v = Music.version.intValue
    var covers by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var count by remember { mutableIntStateOf(0) }
    LaunchedEffect(v) {
        withContext(Dispatchers.IO) {
            val h = Music.history(ctx); count = h.size
            covers = h.take(8).mapNotNull { Music.cover(ctx, it) }.take(4)
        }
    }
    val active by Mix.active
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp)).clickable(onClick = onOpen).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 96.dp, height = 60.dp)) {
            covers.forEachIndexed { i, c ->
                Image(c, null, contentScale = ContentScale.Crop, modifier = Modifier.offset(x = (i * 12).dp).zIndex(-i.toFloat())
                    .graphicsLayer { scaleX = 1f - i * 0.08f; scaleY = 1f - i * 0.08f; alpha = 1f - i * 0.18f }
                    .size(60.dp).clip(RoundedCornerShape(12.dp)))
            }
            if (covers.isEmpty()) Icon(Icons.Rounded.QueueMusic, null, tint = accent, modifier = Modifier.size(40.dp).align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Mix", color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    active -> "Tocando seu mix · ${Mix.index.intValue + 1} de ${Mix.tracks.value.size}"
                    count == 0 -> "Escute umas músicas e monte sua mistura"
                    else -> "Monte uma mistura com $count músicas suas"
                },
                color = Hub.Muted, fontSize = 13.sp,
            )
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Hub.Muted)
    }
}

/**
 * Tela do Mix (referência: carrossel de capas de vidro + barra de controle embaixo).
 * Deslize as capas; toque na capa do meio para colocar/tirar do mix. "Mix automático" monta sozinho.
 */
@Composable
fun MixView(media: MediaState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val v = Music.version.intValue
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    val covers = remember { mutableStateMapOf<String, ImageBitmap?>() }
    val picked = remember { mutableStateListOf<String>() }
    val active by Mix.active
    val mixIdx = Mix.index.intValue

    LaunchedEffect(v) {
        val h = withContext(Dispatchers.IO) { Music.history(ctx) }
        // as do mix tocando primeiro, depois as que você mais ouve
        val inMix = Mix.tracks.value.map { it.id }.toSet()
        tracks = h.sortedWith(compareByDescending<Track> { it.id in inMix }.thenByDescending { it.plays * 3 + (it.last / 86_400_000L).toInt() })
        withContext(Dispatchers.IO) { tracks.forEach { t -> if (!covers.containsKey(t.id)) covers[t.id] = Music.cover(ctx, t) } }
    }

    val pager = rememberPagerState { tracks.size.coerceAtLeast(1) }
    val centerT = tracks.getOrNull(pager.currentPage)
    val centerCover = centerT?.let { covers[it.id] }
    // a cor da tela vem da capa do meio
    var tint by remember { mutableStateOf(Color(0xFFB8651C)) }
    LaunchedEffect(centerT?.id, centerCover) {
        centerCover?.let { c -> tint = withContext(Dispatchers.Default) { runCatching { coverPalette(c.asAndroid())[0] }.getOrNull() } ?: tint }
    }
    val bgTint by animateColorAsState(tint, tween(700), label = "mixTint")

    // quando o mix troca de música, o carrossel vai até ela
    LaunchedEffect(active, mixIdx, tracks.size) {
        val id = Mix.tracks.value.getOrNull(mixIdx)?.id ?: return@LaunchedEffect
        val p = tracks.indexOfFirst { it.id == id }
        if (active && p >= 0) pager.animateScrollToPage(p)
    }

    val screenW = LocalConfiguration.current.screenWidthDp.dp
    val cardW = 210.dp

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // fundo: capa do meio bem desfocada + cor dela (como na referência)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bgTint.copy(alpha = 0.9f), bgTint.copy(alpha = 0.55f), Color(0xFF120A06)))))
        centerCover?.let { Image(it, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f }.blur(90.dp, BlurredEdgeTreatment.Unbounded)) }
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), radius = 1400f)))

        Column(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = 110.dp)) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIcon(Icons.Rounded.ArrowBack, "Voltar") { onClose() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Mix", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (active) "Tocando · ${mixIdx + 1} de ${Mix.tracks.value.size}" else "Toque na capa do meio para pôr no mix",
                        color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
                    )
                }
            }
            Spacer(Modifier.weight(1f))

            if (tracks.isEmpty()) {
                Text("Escute umas músicas no Spotify (com o acesso a notificações ligado) e elas aparecem aqui para você misturar.",
                    color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
            } else {
                // ---------- carrossel de capas de vidro ----------
                HorizontalPager(
                    state = pager,
                    pageSize = PageSize.Fixed(cardW),
                    contentPadding = PaddingValues(horizontal = (screenW - cardW) / 2),
                    pageSpacing = 0.dp,
                    beyondViewportPageCount = 3,
                    modifier = Modifier.fillMaxWidth().height(330.dp),
                ) { page ->
                    val t = tracks[page]
                    val off = (pager.currentPage - page) + pager.currentPageOffsetFraction
                    val a = abs(off).coerceAtMost(3f)
                    val inMix = t.id in picked || (active && Mix.tracks.value.any { it.id == t.id })
                    val playingNow = active && Mix.tracks.value.getOrNull(mixIdx)?.id == t.id
                    Column(
                        Modifier.zIndex(10f - a).graphicsLayer {
                            val sc = 1f - 0.17f * a.coerceAtMost(1.6f)
                            scaleX = sc; scaleY = sc
                            rotationY = off.coerceIn(-1.5f, 1.5f) * 14f
                            // as de trás encostam na do meio (ficam meio por baixo, como na referência)
                            translationX = off * size.width * 0.24f
                            alpha = (1f - 0.28f * a).coerceIn(0f, 1f)
                            cameraDistance = 14f * density
                        }
                            .clip(RoundedCornerShape(26.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = if (inMix) 0.85f else 0.28f), RoundedCornerShape(26.dp))
                            .clickable {
                                if (page != pager.currentPage) scope.launch { pager.animateScrollToPage(page) }
                                else if (t.id in picked) picked.remove(t.id) else picked.add(t.id)
                            }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(Color(0xFF2A2A2C))) {
                            covers[t.id]?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                                ?: Icon(Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(48.dp))
                            if (inMix) Box(
                                Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp).clip(CircleShape)
                                    .background(if (playingNow) Hub.Green else Color.White),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (t.id in picked) Text("${picked.indexOf(t.id) + 1}", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                else Icon(if (playingNow) Icons.Rounded.GraphicEq else Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(t.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                    }
                }
                Spacer(Modifier.height(18.dp))
                // ---------- ações do mix ----------
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassPill("Mix automático", Icons.Rounded.AutoAwesome, Modifier.weight(1f)) {
                        val list = Mix.auto(ctx)
                        picked.clear(); Mix.start(ctx, list)
                    }
                    if (picked.isNotEmpty()) GlassPill("Tocar (${picked.size})", Icons.Rounded.PlayArrow, Modifier.weight(1f), strong = true) {
                        val byId = tracks.associateBy { it.id }
                        Mix.start(ctx, picked.mapNotNull { byId[it] }); picked.clear()
                    } else if (active) GlassPill("Parar mix", Icons.Rounded.Stop, Modifier.weight(1f)) { Mix.stop(ctx) }
                    else centerT?.let { t -> GlassPill("Tocar esta", Icons.Rounded.PlayArrow, Modifier.weight(1f)) { Music.play(ctx, t) } }
                }
            }
            Spacer(Modifier.weight(1f))
        }

        // ---------- barra de controle de vidro (como a da referência) ----------
        val np = media.now
        Row(
            Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = 112.dp).fillMaxWidth()
                .clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIcon(Icons.Rounded.FastRewind, "Anterior", plain = true) { Mix.previous(ctx) }
            GlassIcon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Tocar/pausar", plain = true) { MediaHub.togglePlay(ctx) }
            GlassIcon(Icons.Rounded.FastForward, "Próxima", plain = true) { Mix.next(ctx) }
            Spacer(Modifier.width(6.dp))
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.55f)).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF2A2A2C))) {
                    np?.art?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(np?.title ?: "Nada tocando", color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(np?.artist ?: "", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    val prog = if (np != null && np.durationMs > 0) (np.positionMs.toFloat() / np.durationMs).coerceIn(0f, 1f) else 0f
                    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxWidth(prog).fillMaxHeight().background(Color.White))
                    }
                }
            }
        }
    }
}

private fun ImageBitmap.asAndroid(): android.graphics.Bitmap = this.asAndroidBitmap()

@Composable
private fun GlassIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, plain: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .then(if (plain) Modifier else Modifier.background(Color.White.copy(alpha = 0.14f)).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = Color.White, modifier = Modifier.size(24.dp)) }
}

@Composable
private fun GlassPill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, strong: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier.height(48.dp).clip(CircleShape).background(if (strong) Color.White else Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (strong) Color.Black else Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = if (strong) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
