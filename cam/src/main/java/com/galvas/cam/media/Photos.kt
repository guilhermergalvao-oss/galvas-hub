package com.galvas.cam.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.galvas.cam.core.Enhance
import com.galvas.cam.core.Recipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Abrir fotos no tamanho certo e aplicar o Turbo. */
object Photos {
    /** O ImageDecoder já gira a foto de acordo com a posição do celular. */
    fun load(ctx: Context, uri: Uri, maxSide: Int): Bitmap? = decode(ImageDecoder.createSource(ctx.contentResolver, uri), maxSide)
    fun load(f: File, maxSide: Int): Bitmap? = decode(ImageDecoder.createSource(f), maxSide)

    private fun decode(src: ImageDecoder.Source, maxSide: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(src) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = maxSide.toFloat() / max(info.size.width, info.size.height)
            if (k < 1f) d.setTargetSize(max(1, (info.size.width * k).toInt()), max(1, (info.size.height * k).toInt()))
        }
    }.getOrNull()

    fun pixels(b: Bitmap, w: Int): Pair<IntArray, Int> {
        val h = max(1, b.height * w / b.width)
        val s = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h)
        s.getPixels(px, 0, w, 0, 0, w, h)
        if (s !== b) s.recycle()
        return px to h
    }

    fun recipe(b: Bitmap): Recipe {
        val (small, sh) = pixels(b, 200)
        val cw = min(640, b.width); val ch = min(640, b.height)
        val crop = IntArray(cw * ch)
        b.getPixels(crop, 0, cw, (b.width - cw) / 2, (b.height - ch) / 2, cw, ch)
        return Enhance.analyze(small, 200, sh, crop, cw, ch)
    }

    /** Aplica o Turbo dividindo a foto em faixas, uma por núcleo do processador. */
    suspend fun enhance(b: Bitmap, strength: Float, r: Recipe = recipe(b)): Bitmap = withContext(Dispatchers.Default) {
        val w = b.width; val h = b.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val step = 96
        val next = java.util.concurrent.atomic.AtomicInteger(0)
        val workers = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 6)
        coroutineScope {
            (0 until workers).map {
                async {
                    val src = IntArray(w * (step + 2 * Enhance.HALO)); val dst = IntArray(w * step)
                    while (true) {
                        val y0 = next.getAndAdd(step)
                        if (y0 >= h) break
                        val y1 = min(h, y0 + step)
                        val top = max(0, y0 - Enhance.HALO); val rows = min(h, y1 + Enhance.HALO) - top
                        b.getPixels(src, 0, w, 0, top, w, rows)
                        Enhance.strip(src, top, rows, w, h, y0, y1, dst, r, strength)
                        synchronized(out) { out.setPixels(dst, 0, w, 0, y0, w, y1 - y0) }
                    }
                }
            }.awaitAll()
        }
        out
    }
}
