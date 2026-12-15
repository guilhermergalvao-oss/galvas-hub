package com.galvas.hub.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.system.Collage
import com.galvas.hub.system.CollagePiece
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quadro: escolha as fotos e o tamanho; o app tira o fundo de cada uma e monta a colagem
 * em folha branca, no tamanho exato para imprimir.
 */
@Composable
fun CollageScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pieces = remember { mutableStateListOf<CollagePiece>() }
    var rev by remember { mutableIntStateOf(0) }           // muda quando uma foto troca (fundo/ordem)
    var sizeIdx by remember { mutableIntStateOf(6) }       // 30 × 40
    var custom by remember { mutableStateOf(false) }
    var cw by remember { mutableStateOf("30") }
    var ch by remember { mutableStateOf("40") }
    var landscape by remember { mutableStateOf(false) }
    var margin by remember { mutableFloatStateOf(1.5f) }   // cm
    var gap by remember { mutableFloatStateOf(0.6f) }      // cm
    var working by remember { mutableStateOf<String?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }

    // tamanho final em cm
    val base = Collage.SIZES[sizeIdx]
    val w0 = if (custom) cw.replace(',', '.').toFloatOrNull()?.coerceIn(5f, 200f) ?: 30f else base.wCm
    val h0 = if (custom) ch.replace(',', '.').toFloatOrNull()?.coerceIn(5f, 200f) ?: 40f else base.hCm
    val wCm = if (landscape) maxOf(w0, h0) else minOf(w0, h0)
    val hCm = if (landscape) minOf(w0, h0) else maxOf(w0, h0)
    val dpi = Collage.dpiFor(wCm, hCm)
    val mg = margin.coerceAtMost(minOf(wCm, hCm) / 4)

    val placed = remember(rev, pieces.size, wCm, hCm, mg, gap) {
        Collage.layout(pieces.map { it.aspect }, wCm, hCm, mg, gap)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        savedUri = null
        scope.launch {
            working = "Preparando o recorte de fundo…"
            val ready = Collage.prepare(ctx)
            if (!ready) msg = "O recorte de fundo do Google ainda está baixando. As fotos entram com fundo; toque nelas depois para tirar."
            uris.forEachIndexed { i, u ->
                working = "Tirando o fundo ${i + 1} de ${uris.size}…"
                val bmp = withContext(Dispatchers.IO) { Collage.load(ctx, u) } ?: return@forEachIndexed
                val cut = if (ready) runCatching { Collage.removeBackground(bmp) }.getOrNull() else null
                pieces.add(CollagePiece(System.nanoTime(), bmp, cut, removeBg = cut != null))
                rev++
            }
            working = null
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
                    Label("Colagem para imprimir")
                    Text("Quadro", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
                SquareButton(Icons.Rounded.AddPhotoAlternate, "Adicionar fotos") {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
        }

        // ---------- tamanho ----------
        item {
            Column {
                Label("Tamanho do quadro (cm)", Hub.Text)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Collage.SIZES.forEachIndexed { i, s ->
                        Chip(s.name, !custom && sizeIdx == i) { custom = false; sizeIdx = i; savedUri = null }
                    }
                    Chip("Outro tamanho", custom) { custom = true; savedUri = null }
                }
                if (custom) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CmBox(cw, { cw = it }, Modifier.weight(1f))
                        Text("  ×  ", color = Hub.Muted)
                        CmBox(ch, { ch = it }, Modifier.weight(1f))
                        Text("  cm", color = Hub.Muted)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("▯ Em pé", !landscape) { landscape = false }
                    Chip("▭ Deitado", landscape) { landscape = true }
                }
            }
        }

        // ---------- prévia ----------
        item {
            Column {
                Box(Modifier.fillMaxWidth().background(Color(0xFF151517), RoundedCornerShape(26.dp)).padding(18.dp), contentAlignment = Alignment.Center) {
                    val ratio = wCm / hCm
                    Box(
                        Modifier.fillMaxWidth(if (ratio < 1f) 0.72f else 1f).aspectRatio(ratio)
                            .shadow(14.dp).background(Color.White),
                    ) {
                        val imgs = remember(rev, pieces.size) { pieces.map { it.bitmap.asImageBitmap() } }
                        Canvas(Modifier.fillMaxSize()) {
                            val k = size.width / wCm
                            // margem (tracejado bem claro, só na prévia)
                            drawRect(Color(0x14000000), Offset(mg * k, mg * k), Size(size.width - 2 * mg * k, size.height - 2 * mg * k),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
                            placed.forEach { p ->
                                val img = imgs.getOrNull(p.index) ?: return@forEach
                                drawImage(
                                    img, dstOffset = IntOffset((p.rect.left * k).toInt(), (p.rect.top * k).toInt()),
                                    dstSize = IntSize((p.rect.width() * k).toInt().coerceAtLeast(1), (p.rect.height() * k).toInt().coerceAtLeast(1)),
                                )
                            }
                        }
                        if (pieces.isEmpty()) Text("Toque em + para escolher as fotos", color = Color(0xFF9A9A9A), fontSize = 13.sp,
                            modifier = Modifier.align(Alignment.Center))
                    }
                }
                Spacer(Modifier.height(8.dp))
                val pxW = (wCm / 2.54f * dpi).toInt(); val pxH = (hCm / 2.54f * dpi).toInt()
                Text("${Collage.fmt(wCm)} × ${Collage.fmt(hCm)} cm  ·  $dpi dpi  ·  $pxW × $pxH px",
                    color = Hub.Muted, fontSize = 12.sp, fontFamily = Mono, modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                working?.let { Text(it, color = Hub.Yellow, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                msg?.let { Text(it, color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp)) }
            }
        }

        // ---------- fotos ----------
        if (pieces.isNotEmpty()) item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("Fotos (${pieces.size}) · toque para tirar/voltar o fundo", Hub.Text, Modifier.weight(1f))
                    Text("Misturar", color = Hub.Text, fontSize = 13.sp, modifier = Modifier.clip(CircleShape)
                        .clickable { val l = pieces.shuffled(); pieces.clear(); pieces.addAll(l); rev++; savedUri = null }
                        .padding(horizontal = 10.dp, vertical = 6.dp))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pieces.forEachIndexed { i, p ->
                        key(p.id, rev) {
                            Box(
                                Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFEDEDED))
                                    .border(2.dp, if (p.removeBg && p.cutout != null) Hub.Green else Color.Transparent, RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (p.cutout != null) { p.removeBg = !p.removeBg; rev++; savedUri = null }
                                        else scope.launch {
                                            working = "Tirando o fundo…"
                                            if (Collage.prepare(ctx)) p.cutout = Collage.removeBackground(p.original)
                                            p.removeBg = p.cutout != null
                                            msg = if (p.cutout == null) "Não achei uma pessoa/objeto principal nessa foto; ela fica com o fundo." else null
                                            working = null; rev++
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(p.bitmap.asImageBitmap(), null, modifier = Modifier.fillMaxSize().padding(6.dp))
                                Icon(Icons.Rounded.Close, "Tirar foto", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                                    .size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                                    .clickable { pieces.removeAt(i); rev++; savedUri = null }.padding(3.dp))
                                Text(if (p.removeBg && p.cutout != null) "sem fundo" else "original", color = Color.White, fontSize = 9.sp,
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                        }
                    }
                }
            }
        }

        // ---------- ajustes ----------
        item {
            GlassCard(radius = 24.dp, padding = 16.dp) {
                SliderRow("Margem da folha", "${Collage.fmt((margin * 10).toInt() / 10f)} cm", margin, 0f..5f) { margin = it; savedUri = null }
                SliderRow("Espaço entre as fotos", "${Collage.fmt((gap * 10).toInt() / 10f)} cm", gap, 0f..3f) { gap = it; savedUri = null }
            }
        }

        // ---------- salvar ----------
        item {
            Column {
                PillButton(if (working != null) "Aguarde…" else "Salvar quadro para imprimir", Color.White, Color.Black, Modifier.fillMaxWidth()) {
                    if (pieces.isEmpty() || working != null) return@PillButton
                    scope.launch {
                        working = "Montando o quadro em alta qualidade…"
                        savedUri = withContext(Dispatchers.Default) {
                            runCatching {
                                val big = Collage.render(pieces.toList(), placed, wCm, hCm, dpi)
                                val u = Collage.save(ctx, big, wCm, hCm, dpi); big.recycle(); u
                            }.getOrNull()
                        }
                        working = null
                        msg = if (savedUri != null) "Salvo em Fotos › Pictures › GalvasHub. Na gráfica, peça para imprimir em ${Collage.fmt(wCm)} × ${Collage.fmt(hCm)} cm, sem cortar (100%)."
                        else "Não consegui salvar. Tente um tamanho menor ou menos fotos."
                    }
                }
                savedUri?.let { u ->
                    Spacer(Modifier.height(10.dp))
                    PillButton("Enviar / compartilhar", Color(0xFF232325), Hub.Text, Modifier.fillMaxWidth()) {
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Enviar quadro").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(text, color = if (on) Color.Black else Hub.Text, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier.clip(CircleShape).background(if (on) Color.White else Color(0xFF1C1C1E)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp))
}

@Composable
private fun CmBox(v: String, on: (String) -> Unit, modifier: Modifier) {
    Box(modifier.clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 11.dp)) {
        BasicTextField(v, { on(it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(5)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = TextStyle(color = Hub.Text, fontSize = 16.sp, fontFamily = Mono), cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SliderRow(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, on: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Hub.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = Hub.Text, fontSize = 13.sp, fontFamily = Mono)
    }
    Slider(v, on, valueRange = range, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Hub.Yellow, inactiveTrackColor = Color(0xFF2A2A2C)))
}
