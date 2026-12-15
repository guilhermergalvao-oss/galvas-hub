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
import androidx.compose.ui.graphics.asImageBitmap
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
import com.galvas.hub.system.SpTrack
import com.galvas.hub.system.Spotify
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

/** Um card do carrossel: música do seu histórico ou uma curtida do Spotify. */
private data class MixCard(val id: String, val title: String, val artist: String, val track: Track? = null, val sp: SpTrack? = null)

/**
 * Tela do Mix (referência: carrossel de capas de vidro + barra de controle embaixo).
 * Com o Spotify conectado: mostra só as suas Músicas Curtidas e cria a playlist "Mix Galvas"
 * (no Spotify, o botão "Mix" faz uma música entrar por cima da outra).
 * Sem Spotify: usa as músicas que o app viu você ouvir e toca uma atrás da outra.
 */
@Composable
fun MixView(media: MediaState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hv = Music.version.intValue
    val sv = Spotify.version.intValue
    val spOn = remember(sv) { Spotify.connected(ctx) }
    var cards by remember { mutableStateOf<List<MixCard>>(emptyList()) }
    val covers = remember { mutableStateMapOf<String, ImageBitmap?>() }
    val picked = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var connecting by remember { mutableStateOf(false) }
    val active by Mix.active
    val mixIdx = Mix.index.intValue

    // carrega as músicas
    LaunchedEffect(hv, sv) {
        if (spOn) {
            val cached = Spotify.cachedLiked(ctx)
            cards = cached.map { MixCard(it.id, it.name, it.artist, sp = it) }
            if (cached.isEmpty()) { busy = true; Spotify.refreshLiked(ctx); busy = false }
        } else {
            val h = withContext(Dispatchers.IO) { Music.history(ctx) }
            val inMix = Mix.tracks.value.map { it.id }.toSet()
            cards = h.sortedWith(compareByDescending<Track> { it.id in inMix }.thenByDescending { it.plays * 3 + (it.last / 86_400_000L).toInt() })
                .map { MixCard(it.id, it.title, it.artist, track = it) }
            withContext(Dispatchers.IO) { h.forEach { t -> if (!covers.containsKey(t.id)) covers[t.id] = Music.cover(ctx, t) } }
        }
    }
    // ao abrir com o Spotify ligado, atualiza as curtidas em segundo plano
    LaunchedEffect(spOn) { if (spOn) Spotify.refreshLiked(ctx) }

    val pager = rememberPagerState { cards.size.coerceAtLeast(1) }
    val center = cards.getOrNull(pager.currentPage)
    // a cor da tela vem da capa do meio
    var tint by remember { mutableStateOf(Color(0xFFB8651C)) }
    var centerBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(center?.id, covers[center?.id ?: ""]) {
        val c = center ?: return@LaunchedEffect
        val bmp = c.track?.let { covers[it.id] } ?: c.sp?.thumb?.takeIf { it.isNotBlank() }?.let { url ->
            withContext(Dispatchers.IO) { runCatching { java.net.URL(url).openStream().use { android.graphics.BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull() }
        }
        centerBmp = bmp
        bmp?.let { b -> tint = withContext(Dispatchers.Default) { runCatching { coverPalette(b.asAndroid())[0] }.getOrNull() } ?: tint }
    }
    val bgTint by animateColorAsState(tint, tween(700), label = "mixTint")

    // quando o mix (sem Spotify) troca de música, o carrossel vai até ela
    LaunchedEffect(active, mixIdx, cards.size) {
        if (spOn) return@LaunchedEffect
        val id = Mix.tracks.value.getOrNull(mixIdx)?.id ?: return@LaunchedEffect
        val p = cards.indexOfFirst { it.id == id }
        if (active && p >= 0) pager.animateScrollToPage(p)
    }

    fun makeSpotifyMix(list: List<SpTrack>) {
        busy = true
        scope.launch { msg = Spotify.makeMix(ctx, list); busy = false; picked.clear() }
    }

    val screenW = LocalConfiguration.current.screenWidthDp.dp
    val cardW = 210.dp

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // fundo: capa do meio bem desfocada + cor dela (como na referência)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bgTint.copy(alpha = 0.9f), bgTint.copy(alpha = 0.55f), Color(0xFF120A06)))))
        val bgMod = Modifier.fillMaxSize().graphicsLayer { alpha = 0.5f }.blur(90.dp, BlurredEdgeTreatment.Unbounded)
        when {
            center?.sp != null -> coil.compose.AsyncImage(center.sp.image, null, contentScale = ContentScale.Crop, modifier = bgMod)
            centerBmp != null -> Image(centerBmp!!, null, contentScale = ContentScale.Crop, modifier = bgMod)
        }
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), radius = 1400f)))

        Column(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = 110.dp)) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIcon(Icons.Rounded.ArrowBack, "Voltar") { onClose() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Mix", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            spOn -> "Suas curtidas · ${cards.size} músicas"
                            active -> "Tocando · ${mixIdx + 1} de ${Mix.tracks.value.size}"
                            else -> "Toque na capa do meio para pôr no mix"
                        },
                        color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
                    )
                }
                Row(
                    Modifier.clip(CircleShape).background(if (spOn) Color(0xFF1DB954) else Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape).clickable { connecting = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (spOn) Icons.Rounded.Check else Icons.Rounded.Link, null, tint = if (spOn) Color.Black else Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Spotify", color = if (spOn) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.weight(1f))

            if (cards.isEmpty()) {
                Text(
                    when {
                        busy -> "Buscando suas músicas curtidas…"
                        spOn -> "Não achei músicas curtidas. Curta umas no Spotify e volte aqui."
                        else -> "Conecte o Spotify (botão lá em cima) para usar suas músicas curtidas, ou escute umas músicas e elas aparecem aqui."
                    },
                    color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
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
                    val t = cards[page]
                    val off = (pager.currentPage - page) + pager.currentPageOffsetFraction
                    val a = abs(off).coerceAtMost(3f)
                    val inMix = t.id in picked || (!spOn && active && Mix.tracks.value.any { it.id == t.id })
                    val playingNow = !spOn && active && Mix.tracks.value.getOrNull(mixIdx)?.id == t.id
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
                            if (t.sp != null) coil.compose.AsyncImage(t.sp.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else covers[t.id]?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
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
                    GlassPill(if (busy) "Montando…" else "Mix automático", Icons.Rounded.AutoAwesome, Modifier.weight(1f)) {
                        if (busy) return@GlassPill
                        if (spOn) {
                            // 25 curtidas: mais das recentes, umas antigas, embaralhadas
                            val liked = cards.mapNotNull { it.sp }
                            val list = (liked.take(150).shuffled().take(18) + liked.drop(150).shuffled().take(7)).shuffled()
                            makeSpotifyMix(list)
                        } else { picked.clear(); Mix.start(ctx, Mix.auto(ctx)) }
                    }
                    if (picked.isNotEmpty()) GlassPill(if (spOn) "Criar mix (${picked.size})" else "Tocar (${picked.size})", Icons.Rounded.PlayArrow, Modifier.weight(1f), strong = true) {
                        val byId = cards.associateBy { it.id }
                        if (spOn) makeSpotifyMix(picked.mapNotNull { byId[it]?.sp })
                        else { Mix.start(ctx, picked.mapNotNull { byId[it]?.track }); picked.clear() }
                    } else if (!spOn && active) GlassPill("Parar mix", Icons.Rounded.Stop, Modifier.weight(1f)) { Mix.stop(ctx) }
                    else center?.let { c -> GlassPill("Tocar esta", Icons.Rounded.PlayArrow, Modifier.weight(1f)) {
                        c.sp?.let { Spotify.play(ctx, it) } ?: c.track?.let { Music.play(ctx, it) }
                    } }
                }
                msg?.let { m ->
                    Text(m, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp))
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

        if (connecting) SpotifyConnect(spOn) { connecting = false }
    }
}

/** Janela para conectar o Spotify (passo a passo) ou desconectar. */
@Composable
private fun SpotifyConnect(connected: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var id by remember { mutableStateOf(Spotify.clientId(ctx)) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color(0xFF121213)).padding(20.dp)) {
            Text(if (connected) "Spotify conectado" else "Conectar o Spotify", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            if (connected) {
                Text("O Mix usa as suas Músicas Curtidas e cria a playlist \"${Spotify.PLAYLIST_NAME}\".", color = Hub.Muted, fontSize = 14.sp)
                Spacer(Modifier.height(16.dp))
                GlassPill("Desconectar", Icons.Rounded.LinkOff, Modifier.fillMaxWidth()) { Spotify.logout(ctx); onClose() }
                return@Column
            }
            listOf(
                "Toque em \"Abrir site\" e entre com a sua conta do Spotify.",
                "Clique em \"Create app\". Nome: Galvas Hub. Em \"Redirect URI\" coloque: ${Spotify.REDIRECT}",
                "Marque \"Web API\", aceite os termos e salve.",
                "Copie o \"Client ID\" do app e cole aqui embaixo.",
            ).forEachIndexed { i, t ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text("${i + 1}", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF1DB954)).wrapContentSize())
                    Spacer(Modifier.width(10.dp))
                    Text(t, color = Hub.Muted, fontSize = 14.sp, lineHeight = 19.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            GlassPill("Abrir site", Icons.Rounded.OpenInNew, Modifier.fillMaxWidth()) {
                ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://developer.spotify.com/dashboard"))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (id.isEmpty()) Text("Cole o Client ID aqui", color = Hub.Faint, fontSize = 14.sp)
                androidx.compose.foundation.text.BasicTextField(id, { id = it.trim() }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White), modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
            GlassPill("Entrar no Spotify", Icons.Rounded.Login, Modifier.fillMaxWidth(), strong = true) {
                if (id.length >= 20) { Spotify.login(ctx, id); onClose() }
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
