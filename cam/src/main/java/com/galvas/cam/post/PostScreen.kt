package com.galvas.cam.post

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.cam.media.Library
import com.galvas.cam.ui.*
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun PostScreen(studio: Studio, initial: List<Uri>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val renderer = remember { Renderer(ctx.applicationContext) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(Studio.MAX)) { if (it.isNotEmpty()) studio.start(ctx, it) }
    LaunchedEffect(initial) { if (initial.isNotEmpty()) studio.start(ctx, initial) }
    val open = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    when {
        studio.loading -> Box(Modifier.fillMaxSize().background(Cam.Bg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Cam.Sun); Spacer(Modifier.height(16.dp)); Text("Montando seu post")
            }
        }
        studio.page == null -> Welcome(renderer, onBack, open)
        else -> Editor(studio, renderer, onBack, open)
    }
}

@Composable
private fun Welcome(renderer: Renderer, onBack: () -> Unit, open: () -> Unit) {
    val recent = Library.items.filter { !it.video && !it.isPost }.take(4)
    Column(Modifier.fillMaxSize().background(Cam.Bg).navigationBarsPadding()) {
        TopBar("Criar post", onBack)
        Spacer(Modifier.weight(0.5f))
        // amostra dos modelos, sem foto, só para mostrar a ideia
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp)) {
            listOf("papel" to 0xFFB51222.toInt(), "xadrez" to 0xFF1D4E9E.toInt(), "reveladas" to 0xFF2F6B4A.toInt()).forEach { (t, c) ->
                PagePreview(renderer, Page(0, t, emptyList(), c, 5), emptyMap(), Format.Feed, Modifier.weight(1f).aspectRatio(3f / 4f).clip(RoundedCornerShape(10.dp)))
            }
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 28.dp)) {
            Text("Escolha as fotos, eu monto o resto", fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(10.dp))
            Text("O app acha a cor que combina com elas e cria um carrossel pronto. Depois você muda o que quiser. Com 4 fotos ou mais fica melhor.", color = Cam.Muted, lineHeight = 21.sp)
        }
        Spacer(Modifier.weight(1f))
        Pill(if (recent.isEmpty()) "Escolher fotos do celular" else "Escolher fotos", open, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp).height(56.dp), icon = CamIcons.Gallery, filled = true)
    }
}

@Composable
fun PagePreview(r: Renderer, page: Page, shots: Map<Long, Shot>, f: Format, modifier: Modifier, selected: String? = null, version: Int = 0) {
    Canvas(modifier) {
        version // lido de propósito: redesenha quando um recorte fica pronto
        drawIntoCanvas { r.draw(it.nativeCanvas, page, shots, size.width, f.units, selected) }
    }
}

private enum class Tab(val label: String) { Models("Modelo"), Colors("Cor"), Pieces("Peças"), Size("Formato") }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun Editor(st: Studio, r: Renderer, onBack: () -> Unit, open: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val page = st.page ?: return
    var sel by remember(page.id, page.template) { mutableStateOf<String?>(null) }
    var tab by remember { mutableStateOf(Tab.Models) }
    var saving by remember { mutableStateOf(false) }
    var swapSlot by remember { mutableStateOf<Int?>(null) }
    var texting by remember { mutableStateOf<StickerLayer?>(null) }
    var leave by remember { mutableStateOf(false) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> val s = swapSlot; if (u != null && s != null) st.replace(ctx, s, u); swapSlot = null }
    val layers = remember(page, st.format, st.version, st.shots) { r.layers(page, st.format.units, st.shots) }
    val layer = layers.firstOrNull { it.key == sel && it.key !in page.hidden }

    fun finish(share: Boolean) {
        saving = true
        scope.launch {
            val out = try { st.export(ctx, r) } catch (e: Exception) { emptyList() }
            saving = false
            Library.refresh(ctx)
            if (out.size < st.pages.size) Toast.makeText(ctx, "Algumas páginas não foram salvas. Veja o espaço livre do celular.", Toast.LENGTH_LONG).show()
            else if (!share) Toast.makeText(ctx, if (out.size == 1) "Post salvo na galeria" else "${out.size} páginas salvas na galeria", Toast.LENGTH_LONG).show()
            if (share && out.isNotEmpty()) share(ctx, out, "image/jpeg")
        }
    }
    androidx.activity.compose.BackHandler { if (sel != null) sel = null else leave = true }

    Column(Modifier.fillMaxSize().background(Cam.Bg).navigationBarsPadding()) {
        TopBar("Post", { leave = true }) {
            RoundButton(CamIcons.Undo, "Desfazer", { sel = null; st.undo() }, bg = Color.Transparent, enabled = st.canUndo)
            RoundButton(CamIcons.Save, "Salvar na galeria", { finish(false) }, bg = Color.Transparent, enabled = !saving && !st.cutting)
            Pill(if (saving) "Salvando" else "Postar", { finish(true) }, filled = true, enabled = !saving && !st.cutting, icon = CamIcons.Share)
        }

        // ---- a página ----
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
            val ar = st.format.w.toFloat() / st.format.h
            val w = minOf(maxWidth, maxHeight * ar)
            PagePreview(
                r, page, st.shots, st.format, version = st.version, selected = sel,
                modifier = Modifier.size(w, w / ar).clip(RoundedCornerShape(6.dp)).semantics { contentDescription = "Página do post. Toque numa foto ou adesivo para mudar." }
                    .pointerInput(page.id, page.template, st.format) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val k = 1000f / size.width
                            val cur = st.page ?: return@awaitEachGesture
                            val l = r.hit(cur, st.format.units, st.shots, down.position.x * k, down.position.y * k)
                            var started = false; var dist = 0f
                            do {
                                val e = awaitPointerEvent()
                                val pan = e.calculatePan(); val z = e.calculateZoom()
                                dist += abs(pan.x) + abs(pan.y)
                                if (l != null && (started || dist > viewConfiguration.touchSlop || abs(z - 1f) > 0.01f)) {
                                    if (!started) { started = true; st.remember(); sel = l.key }
                                    st.page?.let { p -> st.set(p.copy(adjust = p.adjust + (l.key to drag(r, st, p, l, pan.x * k, pan.y * k, z)))) }
                                    e.changes.forEach { it.consume() }
                                }
                            } while (e.changes.any { it.pressed })
                            if (!started) sel = if (l == null || sel == l.key) null else l.key
                        }
                    },
            )
            if (st.cutting) Row(Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(20.dp)).background(Cam.Bg.copy(alpha = 0.85f)).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Cam.Sun, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Recortando as pessoas", fontSize = 13.sp)
            }
        }

        // ---- páginas do carrossel ----
        LazyRow(Modifier.fillMaxWidth().height(76.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(st.pages, key = { _, p -> p.id }) { i, p ->
                PagePreview(
                    r, p, st.shots, st.format, version = st.version,
                    modifier = Modifier.fillMaxHeight().aspectRatio(st.format.w.toFloat() / st.format.h).clip(RoundedCornerShape(6.dp))
                        .border(if (i == st.current) 2.dp else 0.dp, if (i == st.current) Cam.Sun else Color.Transparent, RoundedCornerShape(6.dp))
                        .clickable(role = Role.Tab) { st.current = i }.semantics { contentDescription = "Página ${i + 1}"; selected = i == st.current },
                )
            }
            item {
                Box(Modifier.size(52.dp, 64.dp).clip(RoundedCornerShape(6.dp)).background(Cam.Panel).clickable(role = Role.Button) { st.addPage(ctx) }, contentAlignment = Alignment.Center) { Icon(CamIcons.Add, "Nova página", tint = Cam.Text) }
            }
            if (st.pages.size > 1) item {
                Box(Modifier.size(52.dp, 64.dp).clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { st.removePage() }, contentAlignment = Alignment.Center) { Icon(CamIcons.Delete, "Apagar esta página", tint = Cam.Muted) }
            }
        }

        // ---- ferramentas ----
        Column(Modifier.fillMaxWidth().height(152.dp)) {
            if (layer != null) Selected(layer, page, st, onSwap = { swapSlot = it }, onText = { texting = it }) { sel = null }
            else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tab.entries.forEach { t ->
                        Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Tab) { tab = t }, contentAlignment = Alignment.Center) {
                            Text(t.label, color = if (t == tab) Cam.Text else Cam.Muted, fontWeight = if (t == tab) FontWeight.ExtraBold else FontWeight.Normal)
                        }
                    }
                    RoundButton(CamIcons.Shuffle, "Surpreenda-me: embaralhar", { st.shuffle(ctx) }, bg = Cam.Sun.copy(alpha = 0.16f))
                }
                when (tab) {
                    Tab.Models -> LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(Templates.all, key = { it.id }) { t ->
                            val on = t.id == page.template
                            Column(Modifier.clickable(role = Role.Button) { if (!on) st.template(ctx, t.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                PagePreview(
                                    r, remember(t.id, page.accent, page.photos) { Page(0, t.id, Director.fill((page.photos + st.shots.keys).distinct(), t.photos), page.accent, 7) }, st.shots, Format.Feed, version = st.version,
                                    modifier = Modifier.weight(1f).aspectRatio(3f / 4f).clip(RoundedCornerShape(5.dp)).border(if (on) 2.dp else 0.dp, if (on) Cam.Sun else Color.Transparent, RoundedCornerShape(5.dp)),
                                )
                                Text(t.name, fontSize = 12.sp, color = if (on) Cam.Sun else Cam.Muted, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    Tab.Colors -> LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        items((st.palette + listOf(0xFFC4121A, 0xFF1D4E9E, 0xFF2F6B4A, 0xFFE8A81C, 0xFFE58FB1, 0xFF5B3A8C, 0xFFD9561E).map { it.toInt() }).distinct()) { c ->
                            Box(
                                Modifier.size(52.dp).clip(CircleShape).background(Color(c)).border(if (c == page.accent) 3.dp else 1.dp, if (c == page.accent) Cam.Sun else Cam.Line, CircleShape)
                                    .clickable(role = Role.RadioButton) { st.color(c, all = true) }.semantics { contentDescription = "Cor #%06X".format(c and 0xFFFFFF); selected = c == page.accent },
                            )
                        }
                    }
                    Tab.Pieces -> LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val list = layers.filter { it is StickerLayer || it is CutLayer }
                        if (list.isEmpty()) item { Text("Este modelo só tem fotos. Toque em uma para mudar.", color = Cam.Muted) }
                        items(list, key = { it.key }) { l ->
                            val off = l.key in page.hidden
                            Pill((l as? StickerLayer)?.name ?: "Recorte da pessoa", { st.edit { it.copy(hidden = if (off) it.hidden - l.key else it.hidden + l.key) } }, icon = if (off) CamIcons.Hide else CamIcons.Show, on = !off)
                        }
                        if (st.cutFailed && !st.cutting) item { Pill("Tentar recortar de novo", { st.retryCutouts(ctx) }) }
                    }
                    Tab.Size -> Row(Modifier.weight(1f).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Format.entries.forEach { f -> Pill(if (f == Format.Story) "Story 9:16" else "Feed ${f.label}", { st.format = f; sel = null }, on = st.format == f, modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    swapSlot?.let { slot ->
        ModalBottomSheet({ swapSlot = null }, containerColor = Cam.Panel) {
            Text("Trocar foto", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 20.dp))
            LazyRow(contentPadding = PaddingValues(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(st.shots.values.toList(), key = { it.id }) { s ->
                    val img = remember(s.id) { s.bitmap.asImageBitmap() }
                    Image(img, "Usar esta foto", Modifier.size(96.dp, 128.dp).clip(RoundedCornerShape(10.dp)).clickable { st.swap(ctx, slot, s.id); swapSlot = null }, contentScale = ContentScale.Crop)
                }
            }
            Pill("Outra foto do celular", { one.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), icon = CamIcons.Gallery, filled = true)
            Spacer(Modifier.height(24.dp).navigationBarsPadding())
        }
    }
    texting?.let { l -> TextDialog(l, page, { texting = null }) { map -> st.edit { it.copy(texts = it.texts + map) }; texting = null } }
    if (leave) AlertDialog(
        { leave = false }, containerColor = Cam.Panel,
        title = { Text("Sair do post?") }, text = { Text("Você pode começar outro com novas fotos. O que não foi salvo se perde.", color = Cam.Muted) },
        confirmButton = { TextButton({ leave = false; onBack() }) { Text("Sair", color = Cam.Red) } },
        dismissButton = { Row { TextButton({ leave = false; open() }) { Text("Novas fotos", color = Cam.Text) }; TextButton({ leave = false }) { Text("Continuar", color = Cam.Text) } } },
    )
}

/** Foto: arrastar mostra outra parte dela. Adesivo ou recorte: arrastar muda de lugar. */
private fun drag(r: Renderer, st: Studio, p: Page, l: Layer, dx: Float, dy: Float, z: Float): Adjust {
    val a = p.adjust[l.key] ?: Adjust()
    if (l !is PhotoLayer) return a.copy(dx = a.dx + dx, dy = a.dy + dy, zoom = (a.zoom * z).coerceIn(0.4f, 3f))
    val s = p.photos.getOrNull(l.slot)?.let { st.shots[it] } ?: return a
    val d = r.inner(l); val c = r.crop(s, d, l, p)
    // foto torta (reveladas): converte o movimento do dedo para o ângulo dela
    val t = Math.toRadians(-l.angle.toDouble()); val cos = kotlin.math.cos(t).toFloat(); val sin = kotlin.math.sin(t).toFloat()
    val mx = dx * cos - dy * sin; val my = dx * sin + dy * cos
    return a.copy(
        zoom = (a.zoom * z).coerceIn(1f, 5f),
        fx = (c.centerX() - mx * c.width() / d.width()) / s.bitmap.width,
        fy = (c.centerY() - my * c.height() / d.height()) / s.bitmap.height,
    )
}

@Composable
private fun Selected(l: Layer, page: Page, st: Studio, onSwap: (Int) -> Unit, onText: (StickerLayer) -> Unit, done: () -> Unit) {
    val slot = (l as? PhotoLayer)?.slot ?: (l as? CutLayer)?.slot
    val name = when (l) { is StickerLayer -> l.name; is CutLayer -> "Recorte"; else -> "Foto" }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                Text(if (l is PhotoLayer) "Arraste para enquadrar. Pinça dá zoom" else "Arraste para mover. Pinça muda o tamanho", color = Cam.Muted, fontSize = 12.sp)
            }
            RoundButton(CamIcons.Check, "Pronto", done, bg = Color.Transparent)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
            if (slot != null) {
                Pill("Trocar foto", { onSwap(slot) }, icon = CamIcons.Swap)
                val g = page.gray[l.key] ?: (l as? PhotoLayer)?.gray ?: false
                Pill("Preto e branco", { st.edit { it.copy(gray = it.gray + (l.key to !g)) } }, icon = CamIcons.BW, on = g)
            }
            if (l is StickerLayer && l.textKeys.isNotEmpty()) Pill("Mudar texto", { onText(l) }, icon = CamIcons.Text)
            if (l !is PhotoLayer) Pill("Esconder", { st.edit { it.copy(hidden = it.hidden + l.key) }; done() }, icon = CamIcons.Hide)
        }
    }
}

@Composable
private fun TextDialog(l: StickerLayer, page: Page, close: () -> Unit, save: (Map<String, String>) -> Unit) {
    val defs = Templates.byId(page.template).texts.filter { it.first in l.textKeys }
    val vals = remember { mutableStateMapOf<String, String>().apply { defs.forEach { (k, _, d) -> put(k, page.texts[k] ?: d) } } }
    AlertDialog(
        close, containerColor = Cam.Panel, title = { Text("Mudar texto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                defs.forEach { (k, label, _) -> OutlinedTextField(vals[k].orEmpty(), { if (it.length <= 40) vals[k] = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = { TextButton({ save(vals.toMap()) }) { Text("Salvar", color = Cam.Sun) } },
        dismissButton = { TextButton(close) { Text("Cancelar", color = Cam.Text) } },
    )
}

fun share(ctx: Context, uris: List<Uri>, type: String) {
    val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    i.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Postar em"))
}
