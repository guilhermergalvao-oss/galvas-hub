package com.galvas.cam.post

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galvas.cam.core.Colors
import com.galvas.cam.core.Frame
import com.galvas.cam.core.Guide
import com.galvas.cam.media.Library
import com.galvas.cam.media.Photos
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Random
import kotlin.coroutines.resume

/** Guarda o post que está sendo feito e decide como montar a primeira versão. */
class Studio(private val cutter: suspend (Context, Bitmap) -> Pair<Bitmap, Rect>? = Cutout::run) : ViewModel() {
    var shots by mutableStateOf<Map<Long, Shot>>(emptyMap()); private set
    var pages by mutableStateOf<List<Page>>(emptyList()); private set
    var current by mutableIntStateOf(0)
    var format by mutableStateOf(Format.Feed)
    var palette by mutableStateOf<List<Int>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var cutting by mutableStateOf(false); private set
    var cutFailed by mutableStateOf(false); private set
    /** Muda quando um recorte fica pronto, para a tela redesenhar. */
    var version by mutableIntStateOf(0); private set
    var canUndo by mutableStateOf(false); private set

    private val undo = ArrayDeque<List<Page>>()
    private var nextId = 1L
    private val rnd = Random()

    val page get() = pages.getOrNull(current)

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
            cutouts(ctx)
        }
    }

    private suspend fun read(ctx: Context, uris: List<Uri>) = withContext(Dispatchers.IO) {
        uris.mapNotNull { u ->
            val b = Photos.load(ctx, u, 1500) ?: return@mapNotNull null
            val (px, h) = Photos.pixels(b, 48)
            val s = Guide.findSubject(Frame.fromArgb(px, 48, h))
            Shot(nextId++, b, px, s?.cx ?: 0.5f, s?.cy ?: 0.5f, s?.confidence ?: 0f, s?.let { it.h * h / (it.w * 48f) } ?: 1f)
        }
    }

    // ---------------- mudanças (todas com desfazer) ----------------
    fun remember() { undo.addLast(pages); if (undo.size > 40) undo.removeFirst(); canUndo = true }
    fun undo() { undo.removeLastOrNull()?.let { pages = it; current = current.coerceIn(0, it.lastIndex) }; canUndo = undo.isNotEmpty() }
    fun set(p: Page) { pages = pages.map { if (it.id == p.id) p else it } }
    fun edit(change: (Page) -> Page) { val p = page ?: return; remember(); set(change(p)) }

    fun shuffle(ctx: Context) {
        edit { p ->
            val n = Templates.byId(p.template).photos
            // troca as fotos de lugar e também a posição dos adesivos
            val pool = (p.photos + shots.keys.shuffled(rnd)).distinct()
            p.copy(photos = Director.fill(pool.take(maxOf(n, 2)).shuffled(rnd) + pool, n), seed = rnd.nextLong(), adjust = emptyMap())
        }
        cutouts(ctx)
    }

    fun template(ctx: Context, id: String) {
        edit { p -> p.copy(template = id, photos = Director.fill((p.photos + shots.keys).distinct(), Templates.byId(id).photos), adjust = emptyMap(), hidden = emptySet(), gray = emptyMap()) }
        cutouts(ctx)
    }

    fun color(c: Int, all: Boolean) { remember(); pages = pages.map { if (all || it.id == page?.id) it.copy(accent = c) else it } }

    fun addPage(ctx: Context) {
        val p = page ?: return
        remember()
        val t = Templates.all.filter { t -> pages.none { it.template == t.id } }.ifEmpty { Templates.all }.random()
        val used = pages.flatMap { it.photos }.groupingBy { it }.eachCount()
        pages = pages + Page(nextId++, t.id, Director.fill(shots.keys.sortedBy { used[it] ?: 0 }, t.photos), p.accent, rnd.nextLong())
        current = pages.lastIndex
        cutouts(ctx)
    }

    fun removePage() { if (pages.size < 2) return; remember(); pages = pages.filterIndexed { i, _ -> i != current }; current = current.coerceAtMost(pages.lastIndex) }

    fun replace(ctx: Context, slot: Int, uri: Uri) = viewModelScope.launch {
        val s = read(ctx, listOf(uri)).firstOrNull() ?: return@launch
        shots = shots + (s.id to s)
        swap(ctx, slot, s.id)
    }
    fun swap(ctx: Context, slot: Int, id: Long) {
        edit { p -> p.copy(photos = p.photos.mapIndexed { i, o -> if (i == slot) id else o }, adjust = p.adjust.filterKeys { it != "foto${slot + 1}" }) }
        cutouts(ctx)
    }

    // ---------------- tirar o fundo ----------------
    /** Recorta só as fotos que algum modelo em uso precisa. Usa o recorte do próprio Google Play, no celular. */
    private fun cutouts(ctx: Context) {
        if (cutting) return
        val app = ctx.applicationContext
        cutting = true
        viewModelScope.launch {
            try {
                while (true) {
                    val s = pages.flatMap { p -> Templates.byId(p.template).cuts.mapNotNull { p.photos.getOrNull(it) } }
                        .distinct().mapNotNull { shots[it] }.firstOrNull { !it.cutTried } ?: break
                    s.cutTried = true
                    val fg = cutter(app, s.bitmap)
                    if (fg != null) { s.cutBox = fg.second; s.cut = fg.first } else cutFailed = true
                    version++
                }
            } finally { cutting = false }
        }
    }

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
            1 -> listOf("modos", "capa")
            2 -> listOf("papel", "modos", "capa")
            3 -> listOf("editorial", "papel", "reveladas", "modos")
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

object Cutout {
    private val segmenter by lazy { SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()) }

    private class Result(val ok: Boolean, val fg: Bitmap?)

    private suspend fun once(src: Bitmap): Result = suspendCancellableCoroutine { c ->
        try {
            segmenter.process(InputImage.fromBitmap(src, 0))
                .addOnSuccessListener { if (c.isActive) c.resume(Result(true, it.foregroundBitmap)) }
                .addOnFailureListener { if (c.isActive) c.resume(Result(false, null)) }
        } catch (e: Exception) { if (c.isActive) c.resume(Result(false, null)) }
    }

    suspend fun run(ctx: Context, src: Bitmap): Pair<Bitmap, Rect>? {
        // na primeira vez o Google Play ainda baixa o recorte: pede e tenta de novo por ~40 segundos
        var asked = false
        val fg = withTimeoutOrNull(60_000) {
            repeat(9) {
                val r = once(src)
                if (r.ok) return@withTimeoutOrNull r.fg
                if (!asked) {
                    asked = true
                    runCatching { ModuleInstall.getClient(ctx).installModules(ModuleInstallRequest.newBuilder().addApi(segmenter).build()) }
                }
                delay(4500)
            }
            null
        } ?: return null
        return withContext(Dispatchers.Default) { bounds(fg)?.let { fg to it } }
    }

    /** Menor retângulo que contém o recorte. null se sobrou quase nada. */
    fun bounds(b: Bitmap): Rect? {
        val w = b.width; val h = b.height; val row = IntArray(w)
        var l = w; var t = h; var r = -1; var bt = -1; var n = 0
        for (y in 0 until h step 2) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w step 2) if (row[x] ushr 24 > 60) { n++; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y }
        }
        return if (n * 4 < w * h / 100) null else Rect(l, t, minOf(w, r + 2), minOf(h, bt + 2))
    }
}
