package com.galvas.hub.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.system.MediaHub
import com.galvas.hub.system.MediaState
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MusicScreen(media: MediaState, openMix: MutableState<Boolean> = mutableStateOf(false)) {
    val ctx = LocalContext.current
    val np = media.now
    var showMix by remember { mutableStateOf(false) }
    LaunchedEffect(openMix.value) { if (openMix.value) { showMix = true; openMix.value = false } }
    // a aba inteira pega as cores da capa que está tocando
    val accent by animateColorAsState(np?.palette?.get(0) ?: Hub.Green, tween(900), label = "accent")
    val deep by animateColorAsState(np?.palette?.get(1) ?: Hub.Bg, tween(900), label = "deep")

    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.verticalGradient(0f to deep, 0.55f to lerp(deep, Hub.Bg, 0.55f), 1f to Hub.Bg))
            val c = Offset(size.width * 0.5f, size.height * 0.22f)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent), c, size.width), size.width, c)
        },
    ) {
    if (np?.art != null) {
        // capa bem desfocada atrás de tudo, para ficar imersivo
        Image(np.art, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.75f)
                .graphicsLayer { alpha = 0.35f; compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // some aos poucos embaixo, sem linha marcando onde a imagem termina
                    drawRect(Brush.verticalGradient(0f to Color.Black, 0.45f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                }
                .blur(80.dp, BlurredEdgeTreatment.Unbounded))
    }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { ScreenTitle("Player", "Música") }

        // Mix: carrossel das suas músicas para montar uma mistura
        item { MixEntry(accent) { showMix = true } }

        if (!media.access) {
            item {
                GlassCard(glow = accent) {
                    Label("Permissão", accent)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Para mostrar a música, capa e tempo, libere o Galvas Hub em \"Acesso a notificações\". " +
                            "Os botões de tocar/pausar funcionam mesmo sem isso.",
                        color = Hub.Text, fontSize = 15.sp, lineHeight = 21.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier.clip(CircleShape).background(accent).clickable { MediaHub.openAccessSettings(ctx) }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) { Text("Permitir acesso", color = Color.Black, fontWeight = FontWeight.SemiBold) }
                }
            }
        }

        // Capa grande com legenda de vidro
        item {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(34.dp)).background(Color(0xFF151517)),
                contentAlignment = Alignment.Center,
            ) {
                if (np?.art != null) {
                    Image(np.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(40.dp).graphicsLayer { alpha = 0.6f })
                    Image(
                        np.art, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(0.78f).clip(RoundedCornerShape(26.dp))
                            .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(26.dp)),
                    )
                } else {
                    Box(
                        Modifier.fillMaxSize().drawBehind {
                            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent)), size.width * 0.6f)
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.MusicNote, null, tint = accent, modifier = Modifier.size(72.dp)) }
                }
            }
        }

        // Título e artista
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    np?.title?.ifBlank { null } ?: "Nada tocando",
                    color = Hub.Text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
                Text(
                    np?.artist?.ifBlank { null } ?: "Abra o Spotify ou outro player",
                    color = Hub.Muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Barra de tempo (toque para pular)
        item {
            val dur = np?.durationMs ?: 0L
            val p = if (dur > 0) (np!!.positionMs / dur.toFloat()) else 0f
            Column {
                Box(
                    Modifier.fillMaxWidth().pointerInput(dur) {
                        detectTapGestures { o -> if (dur > 0) MediaHub.seek(ctx, (dur * (o.x / size.width)).toLong()) }
                    },
                ) { ProgressLine(p, accent) }
                Row(Modifier.fillMaxWidth()) {
                    Text(fmtTime(np?.positionMs ?: 0), color = Hub.Muted, fontFamily = Mono, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text(fmtTime(dur), color = Hub.Muted, fontFamily = Mono, fontSize = 12.sp)
                }
            }
        }

        // Controles em pílula branca
        item {
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(Color.Black).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).clip(CircleShape).background(Color.White).padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
                ) {
                    CtrlIcon(Icons.Rounded.SkipPrevious, "Anterior", Color.Black) { com.galvas.hub.system.Mix.previous(ctx) }
                    Box(
                        Modifier.size(54.dp).clip(CircleShape).background(Color.Black).clickable { MediaHub.togglePlay(ctx) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Tocar/pausar", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    CtrlIcon(Icons.Rounded.SkipNext, "Próxima", Color.Black) { com.galvas.hub.system.Mix.next(ctx) }
                }
            }
        }

        // Volume em bolinhas
        item { VolumeCard(media, accent) }

        // Volume diferente para cada app
        item { AppVolumeCard() }
    }
    if (showMix) {
        androidx.activity.compose.BackHandler { showMix = false }
        MixView(media) { showMix = false }
    }
    }
}

@Composable
private fun CtrlIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun VolumeCard(media: MediaState, accent: Color) {
    val ctx = LocalContext.current
    val max = media.maxVolume.coerceAtLeast(1)
    var local by remember { mutableStateOf<Float?>(null) }
    val frac = local ?: (media.volume / max.toFloat())
    val shown by animateFloatAsState(frac, label = "vol")
    val dots = 9

    GlassCard(radius = 34.dp, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.VolumeUp, null, tint = Hub.Muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Label("Volume")
            Spacer(Modifier.weight(1f))
            Text("${(shown * 100).roundToInt()}%", color = Hub.Text, fontSize = 26.sp, fontWeight = FontWeight.Light)
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(70.dp)
                .pointerInput(max) {
                    fun setFrom(x: Float) {
                        val f = (x / size.width).coerceIn(0f, 1f)
                        local = f
                        MediaHub.setVolume(ctx, (f * max).roundToInt())
                    }
                    detectHorizontalDragGestures(
                        onDragEnd = { local = null },
                        onDragCancel = { local = null },
                    ) { change, _ -> setFrom(change.position.x) }
                }
                .pointerInput(max) {
                    detectTapGestures { o ->
                        val f = (o.x / size.width).coerceIn(0f, 1f)
                        MediaHub.setVolume(ctx, (f * max).roundToInt())
                    }
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in 0 until dots) {
                val pos = i / (dots - 1f)
                val dist = abs(pos - shown)
                val s = (52f - dist * 70f).coerceIn(16f, 52f)
                val active = pos <= shown + 0.001f
                Box(
                    Modifier.size(s.dp).clip(CircleShape).background(
                        if (active) Brush.radialGradient(listOf(accent, accent.copy(alpha = 0.55f)))
                        else Brush.radialGradient(listOf(Color(0xFF3A3A3C), Color(0xFF1F1F21))),
                    ),
                )
            }
        }
    }
}
