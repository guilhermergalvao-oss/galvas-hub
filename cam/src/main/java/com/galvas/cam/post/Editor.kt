package com.galvas.cam.post

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.cam.core.Wear
import com.galvas.cam.media.Library
import com.galvas.cam.ui.*
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private enum class Tab(val label: String) { Models("Modelo"), Add("Adicionar"), Layers("Camadas"), Colors("Cor"), Size("Formato") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Editor(st: Studio, r: Renderer, onBack: () -> Unit, open: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val page = st.page ?: return
    var sel by remember(page.id, page.template) { mutableStateOf<String?>(null) }
    // true: o dedo mexe na foto por dentro da caixa; false: o dedo leva a caixa inteira
    var inside by remember(sel) { mutableStateOf<Boolean?>(null) }
    var tab by remember { mutableStateOf(Tab.Models) }
    var saving by remember { mutableStateOf(false) }
    var swapping by remember { mutableStateOf<Layer?>(null) }
    var texting by remember { mutableStateOf<StickerLayer?>(null) }
    var leave by remember { mutableStateOf(false) }
    var addCut by remember { mutableStateOf<Boolean?>(null) } // escolhendo foto para adicionar: true = sem fundo
    val image = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        val l = swapping; val c = addCut
        if (u != null) { if (c != null) st.addPhoto(ctx, u, c) { sel = it } else if (l != null) st.replace(ctx, l, u) }
        swapping = null; addCut = null
    }
    val units = st.format.units
    val layers = remember(page, st.format, st.version, st.shots) { r.layers(page, units, st.shots) }
    val layer = layers.firstOrNull { it.key == sel && it.key !in page.hidden }
    val framing = layer is PhotoLayer && (inside ?: fills(layer, page, units))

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

    // o gesto fica vivo entre desenhos: lê sempre os valores atuais
    val nowSel by rememberUpdatedState(sel); val nowInside by rememberUpdatedState(inside)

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
                r, page, st.shots, st.format, version = st.version, selected = layer?.key,
                modifier = Modifier.size(w, w / ar).clip(RoundedCornerShape(6.dp)).semantics { contentDescription = "Página do post. Toque numa foto ou adesivo para mudar." }
                    .pointerInput(page.id, page.template, st.format) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val k = 1000f / size.width; val x = down.position.x * k; val y = down.position.y * k
                            val cur = st.page ?: return@awaitEachGesture
                            val all = r.layers(cur, units, st.shots); val hits = r.hits(cur, units, st.shots, x, y)
                            val was = all.firstOrNull { it.key == nowSel && it.key !in cur.hidden }
                            // a peça escolhida tem prioridade, mesmo com outra na frente: é assim que se puxa a de trás
                            var l = was?.takeIf { r.touches(it, cur, st.shots, all, x, y, loose = true) } ?: hits.firstOrNull()
                            var started = false; var dist = 0f
                            do {
                                val e = awaitPointerEvent()
                                // dois dedos em qualquer lugar mexem na peça escolhida
                                if (!started && was != null && e.changes.count { it.pressed } > 1) l = was
                                val pan = e.calculatePan(); val z = e.calculateZoom(); val turn = e.calculateRotation()
                                dist += abs(pan.x) + abs(pan.y)
                                val t = l
                                if (t != null && (started || dist > viewConfiguration.touchSlop || abs(z - 1f) > 0.01f)) {
                                    if (!started) { started = true; st.remember(); sel = t.key }
                                    val within = t is PhotoLayer && ((if (t.key == was?.key) nowInside else null) ?: fills(t, cur, units))
                                    st.page?.let { p -> st.set(p.copy(adjust = p.adjust + (t.key to drag(r, st, p, t, within, pan.x * k, pan.y * k, z, turn)))) }
                                    e.changes.forEach { it.consume() }
                                }
                            } while (e.changes.any { it.pressed })
                            if (!started) {
                                // tocar de novo no mesmo lugar escolhe o que está atrás
                                val i = hits.indexOfFirst { it.key == nowSel }
                                sel = if (hits.isEmpty()) null else if (i < 0) hits.first().key else hits[(i + 1) % hits.size].key
                            }
                        }
                    },
            )
            st.work?.takeIf { it.isNotEmpty() }?.let { Row(Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(20.dp)).background(Cam.Bg.copy(alpha = 0.85f)).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Cam.Sun, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text(it, fontSize = 13.sp)
            } }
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
            item { Box(Modifier.size(52.dp, 64.dp).clip(RoundedCornerShape(6.dp)).background(Cam.Panel).clickable(role = Role.Button) { st.addPage(ctx) }, contentAlignment = Alignment.Center) { Icon(CamIcons.Add, "Nova página", tint = Cam.Text) } }
            if (st.pages.size > 1) item { Box(Modifier.size(52.dp, 64.dp).clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { st.removePage() }, contentAlignment = Alignment.Center) { Icon(CamIcons.Delete, "Apagar esta página", tint = Cam.Muted) } }
        }

        People(st, page)

        // ---- ferramentas ----
        Column(Modifier.fillMaxWidth().height(if (layer == null && tab == Tab.Layers) 250.dp else 152.dp)) {
            if (layer != null) Selected(layer, page, st, layers, framing, { inside = it }, onSwap = { swapping = it }, onText = { texting = it }) { sel = null }
            else {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                        Tab.entries.forEach { t ->
                            Box(Modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Tab) { tab = t }.padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                                Text(t.label, fontSize = 14.sp, color = if (t == tab) Cam.Text else Cam.Muted, fontWeight = if (t == tab) FontWeight.ExtraBold else FontWeight.Normal)
                            }
                        }
                    }
                    if (!Templates.byId(page.template).special) RoundButton(CamIcons.Shuffle, "Surpreenda-me: embaralhar", { st.shuffle(ctx) }, bg = Cam.Sun.copy(alpha = 0.16f), size = 44.dp)
                }
                when (tab) {
                    Tab.Models -> LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(Templates.shown, key = { it.id }) { t ->
                            val on = t.id == page.template
                            Column(Modifier.clickable(role = Role.Button) { if (!on) st.template(ctx, t.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                PagePreview(
                                    r, remember(t.id, page.accent, page.photos, st.shots) { Page(0, t.id, Director.fill((page.photos + st.shots.keys).distinct().filter { st.shots[it]?.made == false }, t.photos), page.accent, 7) }, st.shots, Format.Feed, version = st.version,
                                    modifier = Modifier.weight(1f).aspectRatio(3f / 4f).clip(RoundedCornerShape(5.dp)).border(if (on) 2.dp else 0.dp, if (on) Cam.Sun else Color.Transparent, RoundedCornerShape(5.dp)),
                                )
                                Text(t.name, fontSize = 12.sp, color = if (on) Cam.Sun else Cam.Muted, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    Tab.Add -> LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item { AddCard("Foto", { Icon(CamIcons.Swap, null, tint = Cam.Text) }) { addCut = false; one.launch(image) } }
                        item { AddCard("Sem fundo", { Icon(CamIcons.Pose, null, tint = Cam.Text) }) { addCut = true; one.launch(image) } }
                        items(Decals.all, key = { it.id }) { d ->
                            val pic = page.photos.firstOrNull()
                            AddCard(d.name, {
                                Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                                    st.version
                                    val bw = 300f; val bh = bw / d.aspect; val k = minOf(size.width / bw, size.height / bh)
                                    drawIntoCanvas { c -> val n = c.nativeCanvas; n.save(); n.translate((size.width - bw * k) / 2, (size.height - bh * k) / 2); n.scale(k, k)
                                        d.draw(r.stickers, n, android.graphics.RectF(0f, 0f, bw, bh), Ink(page.accent, 5, pic?.let { st.shots[it] }) { key -> d.fields.first { it.key == key }.start }); n.restore() }
                                }
                            }) { sel = st.add(ctx, Extra.Kind.Sticker, if (d.takesPhoto) pic ?: 0 else 0, d.id) }
                        }
                    }
                    Tab.Layers -> LayerList(st, page, layers) { sel = it }
                    Tab.Colors -> LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        items((st.palette + listOf(0xFFC4121A, 0xFFFBDDF6, 0xFF1D4E9E, 0xFF2F6B4A, 0xFFE8A81C, 0xFFE58FB1, 0xFF5B3A8C, 0xFFD9561E).map { it.toInt() }).distinct()) { c ->
                            Box(
                                Modifier.size(52.dp).clip(CircleShape).background(Color(c)).border(if (c == page.accent) 3.dp else 1.dp, if (c == page.accent) Cam.Sun else Cam.Line, CircleShape)
                                    .clickable(role = Role.RadioButton) { st.color(c, all = true) }.semantics { contentDescription = "Cor #%06X".format(c and 0xFFFFFF); selected = c == page.accent },
                            )
                        }
                    }
                    Tab.Size -> Row(Modifier.weight(1f).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Format.entries.forEach { f -> Pill(if (f == Format.Story) "Story 9:16" else "Feed ${f.label}", { st.format = f; sel = null }, on = st.format == f, modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    swapping?.let { l ->
        ModalBottomSheet({ swapping = null }, containerColor = Cam.Panel) {
            Text("Trocar foto", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 20.dp))
            LazyRow(contentPadding = PaddingValues(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(st.shots.values.filter { !it.made }, key = { it.id }) { s ->
                    val img = remember(s.id) { s.bitmap.asImageBitmap() }
                    Image(img, "Usar esta foto", Modifier.size(96.dp, 128.dp).clip(RoundedCornerShape(10.dp)).clickable { st.swap(ctx, l, s.id); swapping = null }, contentScale = ContentScale.Crop)
                }
            }
            Pill("Outra foto do celular", { one.launch(image) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), icon = CamIcons.Gallery, filled = true)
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

/** Aparece só quando a foto tem mais de uma pessoa (ou a referência tem, em "trocar de lugar"). */
@Composable
private fun People(st: Studio, page: Page) {
    val ctx = LocalContext.current
    val ref = if (page.template == "troca") st.shots[page.photos.first()]?.takeIf { it.people.size > 1 } else null
    val s = if (ref == null && page.template != "vestir") st.crowd(page) else null
    if (ref == null && s == null) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (ref != null) {
            Text("Entrar no lugar de", color = Cam.Muted, fontSize = 13.sp)
            ref.people.indices.forEach { i -> Pill("Pessoa ${i + 1}", { st.target(ctx, i) }, on = page.target == i) }
        } else if (s != null) {
            Icon(CamIcons.People, null, tint = Cam.Sun, modifier = Modifier.size(20.dp)); val now = page.who[s.id]
            Pill("Juntos", { st.who(ctx, s.id, null) }, on = now == null)
            s.people.indices.forEach { i -> Pill("Só a pessoa ${i + 1}", { st.who(ctx, s.id, i) }, on = now == i) }
            Pill("Fazer uma página de cada", { st.separate(ctx) }, icon = CamIcons.Add)
        }
    }
}

@Composable
private fun AddCard(name: String, art: @Composable () -> Unit, click: () -> Unit) {
    Column(Modifier.width(84.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = click), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp, 62.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF4A4542)), contentAlignment = Alignment.Center) { art() }
        Text(name, fontSize = 11.sp, lineHeight = 13.sp, color = Cam.Muted, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A lista vai da frente (em cima) para trás (embaixo), como uma pilha vista de lado. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColumnScope.LayerList(st: Studio, page: Page, layers: List<Layer>, choose: (String) -> Unit) {
    val ctx = LocalContext.current; val list = layers.filter { it !is BackLayer }.reversed()
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(list, key = { _, l -> l.key }) { i, l ->
            val off = l.key in page.hidden
            Row(Modifier.animateItem().fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(Cam.Panel).clickable(enabled = !off, role = Role.Button, onClickLabel = "Escolher") { choose(l.key) }.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                val pic = st.shots[l.photo?.id]?.takeIf { l is PhotoLayer }
                if (pic != null) Image(remember(pic.id) { pic.bitmap.asImageBitmap() }, null, Modifier.size(28.dp, 36.dp).clip(RoundedCornerShape(5.dp)), contentScale = ContentScale.Crop)
                else Icon(when (l) { is PhotoLayer -> CamIcons.Swap; is CutLayer -> if (l.name in wearNames) CamIcons.Shirt else CamIcons.Pose; else -> CamIcons.Star }, null, tint = Cam.Muted, modifier = Modifier.width(28.dp).height(20.dp)); Spacer(Modifier.width(12.dp))
                Text(l.name, color = if (off) Cam.Muted else Cam.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                RoundButton(CamIcons.Up, "Trazer ${l.name} para a frente", { st.raise(l.key, 1, layers) }, bg = Color.Transparent, enabled = i > 0, size = 44.dp)
                RoundButton(CamIcons.Down, "Mandar ${l.name} para trás", { st.raise(l.key, -1, layers) }, bg = Color.Transparent, enabled = i < list.lastIndex, size = 44.dp)
                RoundButton(if (off) CamIcons.Hide else CamIcons.Show, if (off) "Mostrar ${l.name}" else "Esconder ${l.name}", { st.edit { it.copy(hidden = if (off) it.hidden - l.key else it.hidden + l.key) } }, bg = Color.Transparent, size = 44.dp)
            }
        }
        if (st.cutFailed && !st.cutting) item { Pill("Tentar recortar de novo", { st.retryCutouts(ctx) }) }
    }
}
private val wearNames = Wear.entries.map { it.label } + "Look inteiro"

/** A foto ocupa a página de ponta a ponta? Aí arrastar enquadra, porque mover a caixa só abriria buraco. */
internal fun fills(l: Layer, p: Page, units: Float) = l.box.width() >= 990f && l.box.height() >= units * 0.99f && p.adjustOf(l.key).size == 1f

/** [inside]: arrastar mostra outra parte da foto. Senão, arrastar muda a peça de lugar, pinça muda o tamanho e girar os dedos gira. */
internal fun drag(r: Renderer, st: Studio, p: Page, l: Layer, inside: Boolean, dx: Float, dy: Float, z: Float, turn: Float): Adjust {
    val a = p.adjustOf(l.key)
    if (l !is PhotoLayer || !inside) return a.copy(dx = a.dx + dx, dy = a.dy + dy, size = (a.size * z).coerceIn(0.15f, 4f), turn = a.turn + turn)
    val list = r.layers(p, st.format.units, st.shots); val s = r.shotOf(l, st.shots) ?: return a
    val (c, d) = r.view(l, p, st.shots, list) ?: return a
    // foto torta: converte o movimento do dedo para o ângulo dela
    val t = Math.toRadians(-r.spot(l, p, st.shots, list).angle.toDouble()); val cs = cos(t).toFloat(); val sn = sin(t).toFloat()
    val mx = dx * cs - dy * sn; val my = dx * sn + dy * cs
    return a.copy(
        zoom = (a.zoom * z).coerceIn(if (l.window != null || l.start != null) 0.4f else 1f, 5f),
        fx = (c.centerX() - mx * c.width() / d.width()) / s.bitmap.width, fy = (c.centerY() - my * c.height() / d.height()) / s.bitmap.height,
    )
}

@Composable
private fun Selected(l: Layer, page: Page, st: Studio, all: List<Layer>, framing: Boolean, setInside: (Boolean) -> Unit, onSwap: (Layer) -> Unit, onText: (StickerLayer) -> Unit, done: () -> Unit) {
    val ctx = LocalContext.current
    val extra = page.extras.any { it.key == l.key }; val dress = st.shots[l.photo?.id]?.garment
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(l.name, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, maxLines = 1)
                Text(if (framing) "Arraste para enquadrar. Pinça dá zoom" else "Dois dedos: tamanho e giro", color = Cam.Muted, fontSize = 12.sp, maxLines = 1)
            }
            RoundButton(CamIcons.Behind, "Para trás", { st.raise(l.key, -1, all) }, bg = Color.Transparent)
            RoundButton(CamIcons.Front, "Para a frente", { st.raise(l.key, 1, all) }, bg = Color.Transparent)
            RoundButton(CamIcons.Check, "Pronto", done, bg = Color.Transparent)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            if (l is PhotoLayer) { Pill("Mover a caixa", { setInside(false) }, icon = CamIcons.Move, on = !framing); Pill("Enquadrar a foto", { setInside(true) }, icon = CamIcons.Crop, on = framing) }
            if (l is StickerLayer && l.fields.isNotEmpty()) Pill("Mudar texto", { onText(l) }, icon = CamIcons.Text)
            if (dress != null && dress.worn == null) Wear.entries.forEach { w -> Pill(w.label, { if (w != dress.kind) { done(); st.wearAs(ctx, l, w) } }, on = w == dress.kind) }
            if (l.photo != null && dress == null) Pill("Trocar foto", { onSwap(l) }, icon = CamIcons.Swap)
            if (l is CutLayer && dress == null) Fx.entries.forEach { f -> Pill(f.label, { st.effect(ctx, l.key, f) }, on = (page.fx[l.key] ?: l.fx) == f) }
            if (l is PhotoLayer || l is CutLayer) { val g = page.gray[l.key] ?: (l as? PhotoLayer)?.gray ?: false; Pill("Preto e branco", { st.edit { it.copy(gray = it.gray + (l.key to !g)) } }, icon = CamIcons.BW, on = g) }
            if (l.key in page.adjust) Pill("Voltar ao lugar", { st.edit { it.copy(adjust = it.adjust - l.key) } }, icon = CamIcons.Reset)
            if (extra) Pill("Apagar", { done(); st.remove(l.key) }, icon = CamIcons.Delete) else Pill("Esconder", { st.edit { it.copy(hidden = it.hidden + l.key) }; done() }, icon = CamIcons.Hide)
        }
    }
}

@Composable
private fun TextDialog(l: StickerLayer, page: Page, close: () -> Unit, save: (Map<String, String>) -> Unit) {
    val vals = remember { mutableStateMapOf<String, String>().apply { l.fields.forEach { put(it.key, page.texts[it.key] ?: it.start) } } }
    AlertDialog(
        close, containerColor = Cam.Panel, title = { Text("Mudar texto") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                l.fields.forEach { f -> OutlinedTextField(vals[f.key].orEmpty(), { if (it.length <= 40) vals[f.key] = it }, label = { Text(f.label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = { TextButton({ save(vals.toMap()) }) { Text("Salvar", color = Cam.Sun) } },
        dismissButton = { TextButton(close) { Text("Cancelar", color = Cam.Text) } },
    )
}
