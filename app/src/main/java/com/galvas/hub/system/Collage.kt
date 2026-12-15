package com.galvas.hub.system

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/** Tamanho do quadro em centímetros. */
data class PaperSize(val name: String, val wCm: Float, val hCm: Float)

/** Uma imagem do quadro: a original e o recorte sem fundo (já cortado na medida do que sobrou). */
class CollagePiece(val id: Long, val original: Bitmap, var cutout: Bitmap?, var removeBg: Boolean = true) {
    val bitmap: Bitmap get() = if (removeBg && cutout != null) cutout!! else original
    val aspect: Float get() = bitmap.width.toFloat() / bitmap.height
}

/** Onde cada imagem fica no quadro (em centímetros, a partir do canto de cima). */
data class Placed(val index: Int, val rect: RectF)

object Collage {
    val SIZES = listOf(
        PaperSize("10 × 15", 10f, 15f), PaperSize("13 × 18", 13f, 18f), PaperSize("15 × 21", 15f, 21f),
        PaperSize("A4 · 21 × 29,7", 21f, 29.7f), PaperSize("20 × 30", 20f, 30f), PaperSize("A3 · 29,7 × 42", 29.7f, 42f),
        PaperSize("30 × 40", 30f, 40f), PaperSize("40 × 60", 40f, 60f), PaperSize("50 × 70", 50f, 70f),
    )

    /** Qualidade de impressão: 300 dpi, mas diminui em quadros grandes para o celular aguentar (até ~40 milhões de pontos). */
    fun dpiFor(wCm: Float, hCm: Float): Int {
        val inch2 = (wCm / 2.54f) * (hCm / 2.54f)
        val maxDpi = kotlin.math.sqrt(40_000_000f / inch2).toInt()
        return minOf(300, maxDpi).coerceAtLeast(100)
    }

    // ------------------------------------------------------------------
    //  Tirar o fundo
    // ------------------------------------------------------------------
    private val segmenter by lazy {
        SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
    }

    /** Garante que o recorte do Google já foi baixado no celular (só na primeira vez demora). */
    suspend fun prepare(ctx: Context): Boolean = suspendCancellableCoroutine { c ->
        ModuleInstall.getClient(ctx).installModules(ModuleInstallRequest.newBuilder().addApi(segmenter).build())
            .addOnSuccessListener { if (c.isActive) c.resume(true) }
            .addOnFailureListener { if (c.isActive) c.resume(false) }
    }

    /** Lê a foto (até 1800 px no lado maior, já com a rotação certa). */
    fun load(ctx: Context, uri: Uri, max: Int = 1800): Bitmap? = runCatching {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, b) }
        var s = 1
        while (maxOf(b.outWidth, b.outHeight) / s > max * 2) s *= 2
        var bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
        } ?: return@runCatching null
        // gira de acordo com a foto (câmera do celular salva deitada)
        val rot = runCatching {
            val o = ctx.contentResolver.openInputStream(uri)?.use { android.media.ExifInterface(it) }
                ?.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)
            when (o) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)
        val sc = minOf(1f, max.toFloat() / maxOf(bmp.width, bmp.height))
        if (rot != 0 || sc < 1f) {
            val m = Matrix().apply { postScale(sc, sc); postRotate(rot.toFloat()) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        if (bmp.config != Bitmap.Config.ARGB_8888) bmp = bmp.copy(Bitmap.Config.ARGB_8888, false)
        bmp
    }.getOrNull()

    /**
     * Tira o fundo: o recorte do Google acha a pessoa/objeto principal em qualquer fundo.
     * Depois corta a imagem bem rente ao que sobrou. Devolve null se não achou nada.
     */
    suspend fun removeBackground(src: Bitmap): Bitmap? {
        val fg: Bitmap = suspendCancellableCoroutine<Bitmap?> { c ->
            segmenter.process(InputImage.fromBitmap(src, 0))
                .addOnSuccessListener { r -> if (c.isActive) c.resume(r.foregroundBitmap) }
                .addOnFailureListener { if (c.isActive) c.resume(null) }
        } ?: return null
        return withContext(Dispatchers.Default) { trim(fg) }
    }

    /** Corta as bordas transparentes (deixa uma folguinha). */
    private fun trim(b: Bitmap): Bitmap? {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var bt = -1; var count = 0
        for (y in 0 until h) for (x in 0 until w) {
            if ((px[y * w + x] ushr 24) > 24) {
                count++
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y
            }
        }
        // sobrou muito pouco: o recorte não achou nada que preste
        if (r < 0 || count < w * h * 0.01f) return null
        val pad = (maxOf(r - l, bt - t) * 0.01f).toInt()
        l = (l - pad).coerceAtLeast(0); t = (t - pad).coerceAtLeast(0)
        r = (r + pad).coerceAtMost(w - 1); bt = (bt + pad).coerceAtMost(h - 1)
        return Bitmap.createBitmap(b, l, t, r - l + 1, bt - t + 1)
    }

    // ------------------------------------------------------------------
    //  Montar a colagem
    // ------------------------------------------------------------------
    /**
     * Organiza as imagens em fileiras que ocupam a folha toda (como um mural),
     * respeitando a margem e o espaço entre elas. Tudo em centímetros.
     */
    fun layout(aspects: List<Float>, wCm: Float, hCm: Float, marginCm: Float, gapCm: Float): List<Placed> {
        val n = aspects.size
        if (n == 0) return emptyList()
        val W = wCm - 2 * marginCm; val H = hCm - 2 * marginCm
        var best: List<Placed> = emptyList(); var bestScore = -1f
        for (rows in 1..n) {
            // divide em fileiras com "largura" parecida (na ordem das fotos)
            val target = aspects.sum() / rows
            val groups = mutableListOf<MutableList<Int>>()
            var cur = mutableListOf<Int>(); var acc = 0f
            aspects.forEachIndexed { i, a ->
                val rowsLeftAfter = rows - groups.size - 1          // fileiras que ainda faltam depois desta
                val itemsLeft = n - i                                // fotos que faltam, contando esta
                // fecha a fileira se já encheu (e sobram fotos para as próximas) ou se precisa deixar fotos para as outras
                if (cur.isNotEmpty() && rowsLeftAfter > 0 &&
                    (acc + a / 2 > target || itemsLeft <= rowsLeftAfter)) {
                    groups.add(cur); cur = mutableListOf(); acc = 0f
                }
                cur.add(i); acc += a
            }
            if (cur.isNotEmpty()) groups.add(cur)
            if (groups.size != rows) continue
            // altura de cada fileira para ocupar a largura toda
            val heights = groups.map { g -> (W - gapCm * (g.size - 1)) / g.sumOf { aspects[it].toDouble() }.toFloat() }
            val totalH = heights.sum() + gapCm * (rows - 1)
            val s = minOf(1f, H / totalH)              // se passou da altura, diminui tudo
            val usedH = totalH * s
            var y = marginCm + (H - usedH) / 2
            val placed = mutableListOf<Placed>()
            groups.forEachIndexed { gi, g ->
                val rh = heights[gi] * s
                val rowW = g.sumOf { (aspects[it] * rh).toDouble() }.toFloat() + gapCm * (g.size - 1)
                var x = marginCm + (W - rowW) / 2
                g.forEach { i ->
                    val iw = aspects[i] * rh
                    placed += Placed(i, RectF(x, y, x + iw, y + rh)); x += iw + gapCm
                }
                y += rh + gapCm
            }
            // nota: quanto da folha foi usado, sem deixar nenhuma imagem minúscula
            val area = placed.sumOf { (it.rect.width() * it.rect.height()).toDouble() }.toFloat() / (W * H)
            val smallest = placed.minOf { minOf(it.rect.width(), it.rect.height()) } / minOf(W, H)
            val score = area * (0.6f + 0.4f * minOf(1f, smallest * 4f))
            if (score > bestScore) { bestScore = score; best = placed }
        }
        return best.sortedBy { it.index }
    }

    /** Desenha o quadro no tamanho de impressão. */
    fun render(pieces: List<CollagePiece>, placed: List<Placed>, wCm: Float, hCm: Float, dpi: Int): Bitmap {
        val pxPerCm = dpi / 2.54f
        val out = Bitmap.createBitmap((wCm * pxPerCm).toInt(), (hCm * pxPerCm).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        placed.forEach { pl ->
            val b = pieces.getOrNull(pl.index)?.bitmap ?: return@forEach
            val r = RectF(pl.rect.left * pxPerCm, pl.rect.top * pxPerCm, pl.rect.right * pxPerCm, pl.rect.bottom * pxPerCm)
            c.drawBitmap(b, null, r, p)
        }
        return out
    }

    /** Salva em Fotos > Pictures/GalvasHub como JPEG com a informação de dpi (para a gráfica imprimir no tamanho certo). */
    fun save(ctx: Context, bmp: Bitmap, wCm: Float, hCm: Float, dpi: Int): Uri? = runCatching {
        val name = "quadro-${fmt(wCm)}x${fmt(hCm)}cm-${System.currentTimeMillis() / 1000}.jpg"
        val tmp = File(ctx.cacheDir, name)
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        android.media.ExifInterface(tmp.path).apply {
            setAttribute(android.media.ExifInterface.TAG_X_RESOLUTION, "$dpi/1")
            setAttribute(android.media.ExifInterface.TAG_Y_RESOLUTION, "$dpi/1")
            setAttribute(android.media.ExifInterface.TAG_RESOLUTION_UNIT, "2") // polegadas
            saveAttributes()
        }
        val cr = ctx.contentResolver
        val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/GalvasHub")
        }) ?: return@runCatching null
        cr.openOutputStream(uri)?.use { o -> tmp.inputStream().use { it.copyTo(o) } }
        tmp.delete()
        uri
    }.getOrNull()

    fun fmt(v: Float) = if (v % 1f == 0f) v.toInt().toString() else "%.1f".format(v).replace('.', ',')
}
