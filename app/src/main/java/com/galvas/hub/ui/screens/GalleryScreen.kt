package com.galvas.hub.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.absoluteValue

data class Photo(val id: Long, val uri: Uri, val album: String, val dateSec: Long)

private const val ALL = "Todas"
private val PTL = Locale("pt", "BR")

// ===================== Acesso às fotos =====================

fun hasPhotoAccess(ctx: Context): Boolean {
    fun ok(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 34 -> ok(Manifest.permission.READ_MEDIA_IMAGES) || ok(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> ok(Manifest.permission.READ_MEDIA_IMAGES)
        else -> ok(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

fun photoPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

suspend fun loadPhotos(ctx: Context): List<Photo> = withContext(Dispatchers.IO) {
    val out = mutableListOf<Photo>()
    val cols = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Images.Media.DATE_ADDED,
    )
    try {
        ctx.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols, null, null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                out += Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                    album = c.getString(1) ?: "Outros",
                    dateSec = c.getLong(2),
                )
            }
        }
    } catch (_: SecurityException) {
    }
    out
}

private fun fmtDate(sec: Long): String =
    Instant.ofEpochSecond(sec).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("dd MMM yyyy", PTL)).replace(".", "")

// ===================== Tela da galeria =====================

@Composable
fun GalleryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(hasPhotoAccess(ctx)) }
    var photos by remember { mutableStateOf<List<Photo>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var album by remember { mutableStateOf(ALL) }
    var viewer by remember { mutableStateOf<Int?>(null) }
    val folders = remember { FoldersState(com.galvas.hub.data.Store(ctx)) }
    var openFolder by remember { mutableStateOf<Long?>(null) }

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = hasPhotoAccess(ctx)
    }
    LaunchedEffect(access) {
        if (access) { photos = loadPhotos(ctx); loaded = true }
    }

    BackHandler {
        when {
            viewer != null -> viewer = null
            openFolder != null -> openFolder = null
            else -> onBack()
        }
    }

    val albums = remember(photos) {
        listOf(ALL to photos) + photos.groupBy { it.album }.toList().sortedByDescending { it.second.size }
    }
    val shown = remember(photos, album) { if (album == ALL) photos else photos.filter { it.album == album } }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 130.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Cabeçalho
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                    RoundIcon(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Label(if (loaded) "${photos.size} fotos" else "Fotos")
                        Text("Galeria", color = Hub.Text, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                    }
                }
            }

            if (!access) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    GlassCard(glow = Hub.Yellow) {
                        Text("Permita o acesso às fotos para ver sua galeria aqui.", color = Hub.Text, fontSize = 15.sp)
                        Spacer(Modifier.height(12.dp))
                        PillButton("Permitir fotos", Hub.Yellow, Color.Black) { perm.launch(photoPermissions()) }
                    }
                }
            }

            // Pastas para guardar arquivos, fotos e o que quiser
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.padding(vertical = 6.dp)) { UserFoldersRow(folders) { openFolder = it } }
            }

            item(span = { GridItemSpan(maxLineSpan) }) { PinterestCard() }

            if (access && photos.isNotEmpty()) {
                // Álbuns do celular
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Label("Álbuns", Hub.Text, Modifier.padding(top = 8.dp))
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                        items(albums, key = { it.first }) { (name, list) ->
                            AlbumFolder(name, list.size, list.firstOrNull()?.uri, name == album) { album = name }
                        }
                    }
                }
                // Carrossel em destaque
                item(span = { GridItemSpan(maxLineSpan) }) {
                    CoverFlow(shown.take(20)) { i -> viewer = i }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Label(album, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                }
                // Grade
                itemsIndexed(shown, key = { _, p -> p.id }) { i, p ->
                    AsyncImage(
                        model = p.uri, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1A1A1C)).clickable { viewer = i },
                    )
                }
            } else if (access && loaded) {
                item(span = { GridItemSpan(maxLineSpan) }) { Empty("Nenhuma foto encontrada.") }
            }
        }

        // Dentro de uma pasta
        openFolder?.let { id -> FolderDetail(folders, id) { openFolder = null } }

        // Visualizador em tela cheia
        AnimatedVisibility(viewer != null, enter = fadeIn(), exit = fadeOut()) {
            val start = viewer ?: 0
            PhotoViewer(shown, start) { viewer = null }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, desc: String, bg: Color = Color(0xFF1E1E20), tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(bg).border(1.dp, Color(0x1FFFFFFF), CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp)) }
}

// Álbum no estilo de pasta das referências (foto saindo de dentro da pasta de vidro)
@Composable
private fun AlbumFolder(name: String, count: Int, cover: Uri?, selected: Boolean, onClick: () -> Unit) {
    GlassFolder(
        title = name, subtitle = "$count fotos", selected = selected,
        buttonIcon = if (selected) Icons.Rounded.Check else null,
        onClick = onClick,
        modifier = Modifier.size(width = 140.dp, height = 118.dp),
    ) {
        AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

// Carrossel com o card do meio maior e fundo desfocado (estilo das referências)
@Composable
private fun CoverFlow(list: List<Photo>, onOpen: (Int) -> Unit) {
    if (list.isEmpty()) return
    val state = rememberPagerState { list.size }
    Box(Modifier.fillMaxWidth().height(330.dp).clip(RoundedCornerShape(32.dp)).background(Color(0xFF0E0E0F))) {
        AsyncImage(
            model = list[state.currentPage].uri, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(50.dp).graphicsLayer { alpha = 0.55f },
        )
        HorizontalPager(
            state = state,
            contentPadding = PaddingValues(horizontal = 72.dp),
            pageSpacing = 8.dp,
            modifier = Modifier.fillMaxSize().padding(vertical = 22.dp),
        ) { page ->
            val off = ((state.currentPage - page) + state.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val s = 1f - 0.18f * off
                        scaleX = s; scaleY = s
                        alpha = 1f - 0.45f * off
                        rotationY = 12f * ((page - state.currentPage) - state.currentPageOffsetFraction).coerceIn(-1f, 1f)
                    }
                    .clip(RoundedCornerShape(26.dp))
                    .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(26.dp))
                    .clickable { onOpen(page) },
            ) {
                AsyncImage(model = list[page].uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                // legenda de vidro
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                        .padding(14.dp),
                ) {
                    Column {
                        Text(list[page].album, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                        Text(fmtDate(list[page].dateSec), color = Color.White.copy(alpha = 0.7f), fontFamily = Mono, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoViewer(list: List<Photo>, start: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    if (list.isEmpty()) return
    val state = rememberPagerState(initialPage = start.coerceIn(0, list.lastIndex)) { list.size }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = state, modifier = Modifier.fillMaxSize()) { page ->
            AsyncImage(model = list[page].uri, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        val p = list[state.currentPage]
        Row(
            Modifier.statusBarsPadding().padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(Icons.Rounded.Close, "Fechar") { onClose() }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.album, color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(fmtDate(p.dateSec), color = Hub.Muted, fontFamily = Mono, fontSize = 11.sp)
            }
            RoundIcon(Icons.Rounded.Share, "Compartilhar") {
                val i = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, p.uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(Intent.createChooser(i, "Compartilhar foto").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Spacer(Modifier.width(8.dp))
            RoundIcon(Icons.Rounded.OpenInNew, "Abrir em outro app") {
                try {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW).setDataAndType(p.uri, "image/*")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (_: ActivityNotFoundException) {
                }
            }
        }
        Text(
            "${state.currentPage + 1} / ${list.size}",
            color = Color.White.copy(alpha = 0.7f), fontFamily = Mono, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
        )
    }
}

// ===================== Pinterest (pendente de autorização) =====================

@Composable
private fun PinterestCard() {
    val ctx = LocalContext.current
    // já autorizado: os pins ficam em Mais > Pinterest
    if (com.galvas.hub.data.Store(ctx).getString("pinToken", "").isNotBlank()) return
    fun open(url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }
    GlassCard(radius = 26.dp, glow = Color(0xFFE60023), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFE60023)))
            Spacer(Modifier.width(8.dp))
            Label("Pinterest · falta autorizar", Hub.Text)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Para ver seus Pins aqui, crie uma conta de desenvolvedor no Pinterest e autorize o app. Até lá, use o atalho.",
            color = Hub.Muted, fontSize = 13.sp, lineHeight = 18.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Abrir Pinterest", Color(0xFFE60023), Color.White, Modifier.weight(1f)) {
                val launch = ctx.packageManager.getLaunchIntentForPackage("com.pinterest")
                if (launch != null) ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else open("https://www.pinterest.com")
            }
            PillButton("Autorizar", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) {
                open("https://developers.pinterest.com/apps/")
            }
        }
    }
}

// ===================== Card da galeria na tela inicial =====================

@Composable
fun GalleryCard(onOpen: () -> Unit) {
    val ctx = LocalContext.current
    var recent by remember { mutableStateOf<List<Photo>>(emptyList()) }
    LaunchedEffect(Unit) { if (hasPhotoAccess(ctx)) recent = loadPhotos(ctx).take(3) }

    GlassCard(radius = 32.dp, glow = Hub.Yellow, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PhotoLibrary, null, tint = Hub.Yellow, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Label("Galeria", Hub.Text)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Rounded.ArrowForward, null, tint = Hub.Muted, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(14.dp))
        if (recent.isEmpty()) {
            Text("Toque para abrir suas fotos num visual novo.", color = Hub.Muted, fontSize = 14.sp)
        } else {
            // três fotos em leque
            Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                recent.reversed().forEachIndexed { i, p ->
                    val pos = i - (recent.size - 1) / 2f
                    AsyncImage(
                        model = p.uri, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 110.dp, height = 140.dp)
                            .graphicsLayer {
                                translationX = pos * 80.dp.toPx()
                                rotationZ = pos * 8f
                                scaleX = if (pos == 0f) 1f else 0.9f
                                scaleY = if (pos == 0f) 1f else 0.9f
                            }
                            .clip(RoundedCornerShape(20.dp))
                            .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(20.dp)),
                    )
                }
            }
        }
    }
}
