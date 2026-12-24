package com.galvas.cam.post

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galvas.cam.core.Body
import com.galvas.cam.core.Colors
import com.galvas.cam.core.Frame
import com.galvas.cam.core.Guide
import com.galvas.cam.core.Wear
import com.galvas.cam.media.Library
import com.galvas.cam.media.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Random

/** Guarda o post que está sendo feito e decide como montar a primeira versão. */
class Studio(private val eyes: Vision = PhoneVision) : ViewModel() {
    var shots by mutableStateOf<Map<Long, Shot>>(emptyMap()); private set
    var pages by mutableStateOf<List<Page>>(emptyList()); private set
    var current by mutableIntStateOf(0)
    var format by mutableStateOf(Format.Feed)
    var palette by mutableStateOf<List<Int>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    /** O que está sendo feito agora (recorte, fundo…). null = nada. */
    var work by mutableStateOf<String?>(null); private set
    val cutting get() = work != null
    var cutFailed by mutableStateOf(false); private set
    /** Muda quando um recorte fica pronto, para a tela redesenhar. */
    var version by mutableIntStateOf(0); private set
    var canUndo by mutableStateOf(false); private set

    private val undo = ArrayDeque<List<Page>>()
    private var nextId = 1L
    private val rnd = Random()

    val page get() = pages.getOrNull(current)
    /** Fotos escolhidas pela pessoa (sem as roupas, que o app fabrica). */
    private val pool get() = shots.values.filter { !it.made }.map { it.id }

    companion object { const val MAX = 12 }

    fun start(ctx: Context, uris: List<Uri>) {
        if (loading || uris.isEmpty()) return
        loading = true; undo.clear(); canUndo = false; cutFailed = false
        viewModelScope.launch {
            val list = read(ctx, uris.take(MAX))
            shots = list.associateBy { it.id }
            palette = withContext(Dispatchers.Default) { Colors.palette(list.map { it.tiny }) }
            current = 0
            pages = if (list.isEmpty()) emptyList() else Director.carousel(list, palette.first(), rnd.nextLong()) { nextId++ }
            loading = false
            if (list.isEmpty()) failure = "Não consegui abrir essas fotos."
            cutouts(ctx)
        }
    }

    private suspend fun read(ctx: Context, uris: List<Uri>) = withContext(Dispatchers.IO) {
        uris.mapNotNull { u ->
            val b = Photos.load(ctx, u, 1500) ?: return@mapNotNull null
            val (px, h) = Photos.pixels(b, 48)
            val s = Guide.findSubject(Frame.fromArgb(px, 48, h))
            Shot(nextId++, b, px, s?.cx ?: 0.5f, s?.cy ?: 0.5f, s?.confidence ?: 0f, s?.let { it.h * h / (it.w * 48f) } ?: 1f, findFaces(b))
        }
    }

    // ---------------- mudanças (todas com desfazer) ----------------
    fun remember() { undo.addLast(pages); if (undo.size > 40) undo.removeFirst(); canUndo = true }
    fun undo() { undo.removeLastOrNull()?.let { pages = it; current = current.coerceIn(0, it.lastIndex) }; canUndo = undo.isNotEmpty() }
    fun set(p: Page) { pages = pages.map { if (it.id == p.id) p else it } }
    fun edit(change: (Page) -> Page) { val p = page ?: return; remember(); set(change(p)) }

    fun shuffle(ctx: Context) {
        if (page?.let { Templates.byId(it.template).special } != false) return
        edit { p ->
            val n = Templates.byId(p.template).photos
            // troca as fotos de lugar e também a posição dos adesivos
            val pool = (p.photos.filter { it in pool } + pool.shuffled(rnd)).distinct()
            p.copy(photos = Director.fill(pool.take(maxOf(n, 2)).shuffled(rnd) + pool, n), seed = rnd.nextLong(), adjust = p.adjust.filterKeys { k -> p.extras.any { it.key == k } })
        }
        cutouts(ctx)
    }

    fun template(ctx: Context, id: String) {
        edit { p ->
            // o que a pessoa adicionou por conta própria continua na página
            val mine = p.extras.map { it.key }.toSet()
            p.copy(
                template = id, photos = Director.fill((p.photos.filter { it in pool } + pool).distinct(), Templates.byId(id).photos), order = emptyList(),
                adjust = p.adjust.filterKeys { it in mine }, hidden = p.hidden.filter { it in mine }.toSet(), gray = p.gray.filterKeys { it in mine }, fx = p.fx.filterKeys { it in mine },
            )
        }
        cutouts(ctx)
    }

    fun color(c: Int, all: Boolean) { remember(); pages = pages.map { if (all || it.id == page?.id) it.copy(accent = c) else it } }

    fun addPage(ctx: Context) {
        val p = page ?: return
        remember()
        val t = Templates.shown.filter { t -> pages.none { it.template == t.id } }.ifEmpty { Templates.shown }.random()
        val used = pages.flatMap { it.photos }.groupingBy { it }.eachCount()
        pages = pages + Page(nextId++, t.id, Director.fill(pool.sortedBy { used[it] ?: 0 }, t.photos), p.accent, rnd.nextLong())
        current = pages.lastIndex
        cutouts(ctx)
    }

    fun removePage() { if (pages.size < 2) return; remember(); pages = pages.filterIndexed { i, _ -> i != current }; current = current.coerceAtMost(pages.lastIndex) }

    // ---------------- trocar foto e adicionar peças ----------------
    /** Troca a foto de uma peça: a do modelo (pelo lugar dela na lista) ou a de uma peça extra. */
    fun swap(ctx: Context, layer: Layer, id: Long) {
        edit { p ->
            val e = p.extras.firstOrNull { it.key == layer.key }
            val rest = p.adjust.filterKeys { it != layer.key || layer !is PhotoLayer } + (p.adjust[layer.key]?.let { a -> if (layer is PhotoLayer) mapOf(layer.key to a.copy(zoom = 1f, fx = null, fy = null)) else null } ?: emptyMap())
            if (e != null) p.copy(extras = p.extras.map { if (it.key == e.key) it.copy(photo = id) else it }, adjust = rest)
            else p.copy(photos = p.photos.mapIndexed { i, o -> if (i == layer.photo?.slot) id else o }, adjust = rest)
        }
        cutouts(ctx)
    }
    fun replace(ctx: Context, layer: Layer, uri: Uri) = viewModelScope.launch { load(ctx, uri)?.let { swap(ctx, layer, it.id) } }

    private suspend fun load(ctx: Context, uri: Uri): Shot? {
        val s = read(ctx, listOf(uri)).firstOrNull() ?: return null
        shots = shots + (s.id to s); return s
    }

    /** Coloca uma peça nova na frente de tudo e devolve o nome dela. */
    fun add(ctx: Context, kind: Extra.Kind, photo: Long = 0, sticker: String = ""): String {
        val key = "extra${nextId++}"
        edit { it.copy(extras = it.extras + Extra(key, kind, photo, sticker), order = if (it.order.isEmpty()) it.order else it.order + key) }
        cutouts(ctx); return key
    }
    fun addPhoto(ctx: Context, uri: Uri, cut: Boolean, done: (String) -> Unit) = viewModelScope.launch { load(ctx, uri)?.let { done(add(ctx, if (cut) Extra.Kind.Cut else Extra.Kind.Photo, it.id)) } }
    fun remove(key: String) = edit { it.copy(extras = it.extras.filter { e -> e.key != key }, order = it.order - key) }

    /** Move a peça uma camada ([by] = 1 para a frente, -1 para trás) ou até o fim (±99). */
    fun raise(key: String, by: Int, all: List<Layer>) = edit { p ->
        val keys = all.filter { it !is BackLayer }.map { it.key }.toMutableList(); val i = keys.indexOf(key)
        if (i < 0) return@edit p
        keys.removeAt(i); keys.add((i + by).coerceIn(0, keys.size), key); p.copy(order = keys)
    }

    // ---------------- mais de uma pessoa na foto ----------------
    /** Foto da página com mais de uma pessoa recortada, se houver. */
    fun crowd(p: Page): Shot? = p.photos.firstNotNullOfOrNull { shots[it]?.takeIf { s -> s.people.size > 1 && !s.made } }
    fun who(ctx: Context, photo: Long, person: Int?) { edit { p -> p.copy(who = if (person == null) p.who - photo else p.who + (photo to person)) }; cutouts(ctx) }
    /** Deixa esta página com todos juntos e cria uma página para cada pessoa sozinha. */
    fun separate(ctx: Context) {
        val p = page ?: return; val s = crowd(p) ?: return
        remember()
        val at = pages.indexOf(p); val solo = s.people.indices.map { p.copy(id = nextId++, who = p.who + (s.id to it), adjust = emptyMap()) }
        pages = pages.map { if (it.id == p.id) it.copy(who = it.who - s.id) else it }.toMutableList().apply { addAll(at + 1, solo) }
        cutouts(ctx)
    }

    // ---------------- referências ----------------
    /** Página com a pessoa de [mine] no lugar de quem está em [ref]. */
    fun swapInto(ctx: Context, ref: Uri, mine: Uri) = fresh(ctx, listOf(ref, mine)) { (r, m) -> Page(nextId++, "troca", listOf(r.id, m.id), palette.first(), rnd.nextLong()) }
    /** O mesmo modelo da referência, com as fotos da pessoa. [accent] = cor da referência, se ela for a graça do modelo. */
    fun like(ctx: Context, template: String, accent: Int?, uris: List<Uri>) = fresh(ctx, uris.take(MAX)) { list ->
        val hero = list.sortedByDescending { it.strong + it.tall.coerceIn(0.5f, 2.5f) * 0.6f }
        if (accent != null) palette = (listOf(accent) + palette).distinct()
        Page(nextId++, template, Director.fill(hero.map { it.id }, Templates.byId(template).photos), accent ?: palette.first(), rnd.nextLong())
    }
    fun target(ctx: Context, n: Int) { edit { it.copy(target = n, adjust = it.adjust - "eu") }; cutouts(ctx) }

    private fun fresh(ctx: Context, uris: List<Uri>, make: suspend (List<Shot>) -> Page?) {
        if (loading) return
        loading = true; undo.clear(); canUndo = false; cutFailed = false
        viewModelScope.launch {
            try {
                val list = read(ctx, uris)
                if (list.size < uris.size) { pages = emptyList(); failure = "Não consegui abrir uma das fotos."; return@launch }
                shots = list.associateBy { it.id }; palette = withContext(Dispatchers.Default) { Colors.palette(list.map { it.tiny }) }; current = 0
                pages = listOfNotNull(make(list))
            } finally { loading = false }
            cutouts(ctx)
        }
    }
    /** Aviso para mostrar uma vez. */
    var failure by mutableStateOf<String?>(null)

    /** Veste em [mine] as roupas da referência: peças soltas sobre fundo liso ou o look de uma pessoa. */
    fun dress(ctx: Context, look: Uri, mine: Uri) = fresh(ctx, listOf(mine, look)) { (me, ref) ->
        val body = bodyOf(ctx, me)?.takeIf { it.usable }
        val list = withContext(Dispatchers.Default) { garments(ctx, ref, me.id) }
        if (body == null) failure = "Não achei uma pessoa de corpo inteiro na sua foto. Tente outra, de frente e mostrando dos ombros aos pés."
        else if (list.isEmpty()) failure = "Não consegui separar as roupas dessa referência. Funciona melhor com fundo liso ou com uma pessoa só."
        if (body == null || list.isEmpty()) return@fresh null
        val made = withContext(Dispatchers.Default) { list.mapNotNull { sew(it, me, body) } }
        shots = mapOf(me.id to me) + made.associateBy { it.id }
        // calça por baixo, camisa por cima, acessórios na frente
        val order = made.sortedBy { listOf(Wear.Shoes, Wear.Pants, Wear.Top, Wear.Hat, Wear.Extra).indexOf(it.garment!!.kind) }
        Page(nextId++, "vestir", listOf(me.id) + order.map { it.id }, palette.first(), rnd.nextLong())
    }

    private suspend fun garments(ctx: Context, ref: Shot, onto: Long): List<Garment> {
        val flat = Craft.pieces(ref.bitmap)
        val body = eyes.body(ref.bitmap)?.takeIf { it.usable }
        // look vestido em alguém: precisa de corpo de verdade na foto, não de roupa esticada no chão
        if (body != null && ref.faces.isNotEmpty() || flat.isEmpty()) {
            cutOf(ctx, ref); val p = ref.cut ?: return flat.map { Garment(it.first, it.second, onto) }
            if (body != null) Craft.clothes(ref.bitmap, p, body)?.let { return listOf(Garment(it, Wear.Top, onto, body)) }
            return listOf(Garment(p, Wear.Top, onto))
        }
        return flat.map { Garment(it.first, it.second, onto) }
    }
    private fun sew(g: Garment, me: Shot, body: Body): Shot? {
        val b = Craft.wear(g, body, me.bitmap.width, me.bitmap.height); val p = Piece.of(b, minShare = 0.0003f); b.recycle()
        return p?.let { Shot(nextId++, me.bitmap, me.tiny, me.fx, me.fy, 0f, made = true).apply { cut = it; cutTried = true; garment = g } }
    }
    /** A mesma peça, vestida como outra coisa (o app achou que era camisa e era calça). */
    fun wearAs(ctx: Context, layer: Layer, kind: Wear) = viewModelScope.launch {
        val old = shots[layer.photo?.id] ?: return@launch; val g = old.garment ?: return@launch; val me = shots[g.onto] ?: return@launch; val body = bodyOf(ctx, me) ?: return@launch
        val s = withContext(Dispatchers.Default) { sew(Garment(g.piece, kind, g.onto), me, body) } ?: return@launch
        shots = shots + (s.id to s)
        edit { p -> p.copy(photos = p.photos.map { if (it == old.id) s.id else it }, order = p.order.map { if (it == "roupa${old.id}") "roupa${s.id}" else it }) }
    }

    private suspend fun cutOf(ctx: Context, s: Shot) {
        if (s.cutTried) return
        s.cutTried = true
        val r = eyes.cut(ctx, s.bitmap, s.faces)
        if (r != null) { s.people = r.each; s.cut = r.all } else cutFailed = true
    }
    private suspend fun bodyOf(ctx: Context, s: Shot, who: Int = -1): Body? {
        s.bodies[who]?.let { return it }
        cutOf(ctx, s); val p = s.piece(who)
        // com mais gente na foto, o detector olha só para o recorte da pessoa certa
        val b = if (who >= 0 && p != null) withContext(Dispatchers.Default) { Bitmap.createBitmap(p.bitmap.width, p.bitmap.height, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(0xFF8A8A8A.toInt()); android.graphics.Canvas(b).drawBitmap(p.bitmap, 0f, 0f, null) } }
            .let { eyes.body(it) }?.moved(p.box.left.toFloat(), p.box.top.toFloat()) else eyes.body(s.bitmap)
        return (b ?: p?.box?.takeIf { it.height() > it.width() * 1.6f }?.let { Body.guess(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) })?.also { s.bodies[who] = it }
    }

    // ---------------- fila do trabalho pesado ----------------
    private var pending = false
    private val told = HashSet<Pair<Long, Long>>()
    /** Faz o que as páginas em uso ainda precisam: recortes, fundos sem a pessoa, poses e efeitos. */
    fun cutouts(ctx: Context) {
        if (work != null) { pending = true; return }
        val app = ctx.applicationContext
        work = ""
        viewModelScope.launch {
            try {
                do { pending = false; for (p in pages.toList()) needs(app, p) } while (pending)
            } finally { work = null; version++ }
        }
    }

    private suspend fun needs(ctx: Context, p: Page) {
        val t = Templates.byId(p.template)
        val cut = (t.cuts.mapNotNull { p.photos.getOrNull(it) } + p.extras.filter { it.kind == Extra.Kind.Cut }.map { it.photo } + p.who.keys).distinct().mapNotNull { shots[it] }
        for (s in cut) if (!s.cutTried) { work = "Recortando as pessoas"; cutOf(ctx, s); version++ }
        suspend fun erase(s: Shot, key: Int) {
            if (s.clean.containsKey(key)) return
            work = "Refazendo o fundo"
            val done = withContext(Dispatchers.Default) {
                if (key >= 100) s.people.filterIndexed { i, _ -> i != key - 100 }.let { out -> out.foldIndexed(s.bitmap) { n, b, who -> Craft.erase(b, who, out.drop(n + 1) + s.people[key - 100]) } }
                else s.piece(key)?.let { Craft.erase(s.bitmap, it, if (key < 0) emptyList() else s.people.filterIndexed { i, _ -> i != key }) }
            } ?: return
            s.clean[key] = done; version++
        }
        if (t.id == "troca") {
            val ref = shots[p.photos[0]] ?: return; val me = shots[p.photos[1]] ?: return; val k = if (ref.people.isEmpty()) -1 else p.target
            work = "Copiando a pose"; bodyOf(ctx, ref, k); val mine = bodyOf(ctx, me, p.who[me.id] ?: -1); erase(ref, k)
            if (told.add(ref.id to me.id)) {
                val legs = listOf(Body.KL, Body.KR); val there = ref.bodies[k]
                if (ref.cut == null) failure = "Não achei uma pessoa nessa referência. Se ela já é uma montagem, use \"Usar em um post\"."
                else if (me.cut == null) failure = "Não consegui recortar você nessa foto. Tente uma com mais luz e o fundo mais simples."
                else if (there != null && legs.any { there.ok[it] } && (mine == null || legs.none { mine.ok[it] })) failure = "Na referência aparece o corpo todo e a sua foto está cortada. Com uma foto de corpo inteiro o encaixe fica melhor."
            }
        }
        t.clean.mapNotNull { p.photos.getOrNull(it)?.let(shots::get) }.forEach { erase(it, -1) }
        p.who.forEach { (id, n) -> shots[id]?.let { if (n < it.people.size) erase(it, 100 + n) } }
        val r = p.fx.values + when (t.id) { "contorno" -> listOf(Fx.Glow); "gemeo" -> listOf(Fx.Comic); "rasgado" -> listOf(Fx.Slices); else -> emptyList() }
        if (r.isNotEmpty()) withContext(Dispatchers.Default) { cut.forEach { s -> s.piece(p.who[s.id] ?: -1)?.let { pc -> r.distinct().forEach(pc::prepare) } } }
        version++
    }
    fun effect(ctx: Context, key: String, fx: Fx) { edit { it.copy(fx = it.fx + (key to fx)) }; cutouts(ctx) }

    fun retryCutouts(ctx: Context) { cutFailed = false; shots.values.forEach { if (it.cut == null) it.cutTried = false }; cutouts(ctx) }

    /** Salva as páginas na galeria e devolve os endereços para compartilhar. */
    suspend fun export(ctx: Context, r: Renderer): List<Uri> = withContext(Dispatchers.Default) {
        val stamp = Library.stamp()
        pages.mapIndexedNotNull { i, p ->
            val b = r.export(p, shots, format)
            Library.saveBitmap(ctx, b, "POST_${stamp}_${i + 1}").also { b.recycle() }
        }
    }
}

/** A parte "criativa": escolhe quais fotos vão em qual modelo. */
object Director {
    /** Repete fotos quando faltam, evitando a mesma lado a lado. */
    fun fill(ids: List<Long>, n: Int): List<Long> = if (ids.isEmpty()) emptyList() else List(n) { ids[it % ids.size] }

    fun carousel(list: List<Shot>, accent: Int, seed: Long, id: () -> Long): List<Page> {
        val r = Random(seed)
        // fotos em pé com um assunto claro são as "principais"; o resto entra como detalhe
        val hero = list.sortedByDescending { it.strong + (if (it.aspect < 0.9f) 0.5f else 0f) + it.tall.coerceIn(0.5f, 2.5f) * 0.6f }
        val wide = list.sortedByDescending { it.aspect }
        val order = when (list.size) {
            1 -> listOf("modos", "contorno", "quebra", "capa")
            2 -> listOf("papel", "modos", "contorno", "quebra")
            3 -> listOf("editorial", "papel", "contorno", "reveladas", "quebra")
            else -> listOf("papel", "modos", "trio", "xadrez", "editorial")
        }
        var h = 0
        return order.map { t ->
            val tpl = Templates.byId(t)
            val lead = hero[h % hero.size]
            val ids: List<Long> = when (t) {
                "papel" -> { val top = wide.first(); listOf(top) + list.filter { it !== top }.sortedBy { it.strong } }
                "editorial" -> { h++; val w = wide.first { it !== lead || list.size == 1 }; listOf(lead, w) + hero.filter { it !== lead && it !== w } }
                "xadrez", "reveladas" -> list.shuffled(r)
                else -> { h++; listOf(lead) + hero.filter { it !== lead }.shuffled(r) }
            }.map { it.id }
            Page(id(), t, fill(ids, tpl.photos), accent, r.nextLong())
        }
    }
}
