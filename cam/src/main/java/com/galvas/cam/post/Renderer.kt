package com.galvas.cam.post

import android.content.Context
import android.graphics.*
import kotlin.math.max
import kotlin.math.min

/** Desenha uma página. O mesmo código faz a prévia na tela e a imagem final, então o que se vê é o que sai. */
class Renderer(ctx: Context) {
    val stickers = Stickers(ctx)
    private val grayFilter = ColorMatrixColorFilter(ColorMatrix().apply {
        setSaturation(0f); postConcat(ColorMatrix(floatArrayOf(1.12f, 0f, 0f, 0f, -12f, 0f, 1.12f, 0f, 0f, -12f, 0f, 0f, 1.12f, 0f, -12f, 0f, 0f, 0f, 1f, 0f)))
    })

    fun layers(page: Page, h: Float, shots: Map<Long, Shot>): List<Layer> = with(Templates.byId(page.template)) {
        Kit(page, h) { slot -> page.photos.getOrNull(slot)?.let { shots[it] }?.let { s -> s.cutBox?.let { it.exactCenterX() / s.bitmap.width } ?: s.fx } ?: 0.5f }.build()
    }

    /** Caixa da peça depois dos ajustes feitos com o dedo. */
    fun placed(l: Layer, page: Page): RectF {
        val b = RectF(l.box)
        if (l is PhotoLayer || l is BackLayer || l is CutLayer && l.over != null) return b
        val a = page.adjust[l.key] ?: return b
        val w = b.width() * a.zoom; val h = b.height() * a.zoom
        val cx = b.centerX() + a.dx; val cy = b.centerY() + a.dy
        return RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
    }

    /** Espaço da foto sem a moldura. */
    fun inner(l: PhotoLayer) = RectF(l.box.left + l.border, l.box.top + l.border, l.box.right - l.border, l.box.bottom - l.bottomBorder)

    /** Pedaço da foto que aparece no espaço [d], centrado no assunto. */
    fun crop(s: Shot, d: RectF, l: PhotoLayer, page: Page): RectF {
        val a = page.adjust[l.key]
        // foto repetida na mesma página entra mais de perto, como um detalhe
        val again = if (page.photos.getOrNull(l.slot)?.let { page.photos.indexOf(it) < l.slot } == true) 1.8f else 1f
        val bw = s.bitmap.width.toFloat(); val bh = s.bitmap.height.toFloat()
        val k = max(d.width() / bw, d.height() / bh) * again * (a?.zoom ?: 1f)
        val w = min(bw, d.width() / k); val h = min(bh, d.height() / k)
        val x = ((a?.fx ?: s.fx) * bw - w / 2).coerceIn(0f, bw - w); val y = ((a?.fy ?: s.fy) * bh - h / 2).coerceIn(0f, bh - h)
        return RectF(x, y, x + w, y + h)
    }

    fun draw(c: Canvas, page: Page, shots: Map<Long, Shot>, width: Float, units: Float, selected: String? = null) {
        c.save(); c.scale(width / 1000f, width / 1000f); c.clipRect(0f, 0f, 1000f, units)
        c.drawColor(page.accent)
        val list = layers(page, units, shots)
        for (l in list) if (l.key !in page.hidden) {
            val b = placed(l, page)
            c.save(); c.rotate(l.angle, b.centerX(), b.centerY())
            when (l) {
                is BackLayer -> if (l.paper) stickers.fillPaper(c, b, l.color, page.seed) else c.drawRect(b, Paint().apply { color = l.color })
                is PhotoLayer -> photo(c, l, page, shots)
                is CutLayer -> cut(c, l, b, page, shots, list)
                is StickerLayer -> l.draw(stickers, c, b)
            }
            c.restore()
        }
        selected?.let { key ->
            list.firstOrNull { it.key == key }?.let { l ->
                val b = placed(l, page); c.rotate(l.angle, b.centerX(), b.centerY()); b.inset(3f, 3f)
                c.drawRect(b, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 9f; alpha = 110 })
                c.drawRect(b, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD21F.toInt(); style = Paint.Style.STROKE; strokeWidth = 5f })
            }
        }
        c.restore()
    }

    private fun bitmap(c: Canvas, b: Bitmap, src: RectF, dst: RectF, gray: Boolean) {
        val m = Matrix().apply { setRectToRect(src, dst, Matrix.ScaleToFit.FILL) }
        c.save(); c.clipRect(dst)
        c.drawBitmap(b, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { if (gray) colorFilter = grayFilter })
        c.restore()
    }

    private fun photo(c: Canvas, l: PhotoLayer, page: Page, shots: Map<Long, Shot>) {
        if (l.border > 0 || l.shadow) c.drawRect(l.box, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = l.borderColor; if (l.shadow) setShadowLayer(26f, 0f, 12f, 0x80000000.toInt()) })
        val d = inner(l)
        val s = page.photos.getOrNull(l.slot)?.let { shots[it] }
        if (s == null) c.drawRect(d, Paint().apply { color = 0xFF2E2A28.toInt() })
        else bitmap(c, s.bitmap, crop(s, d, l, page), d, page.gray[l.key] ?: l.gray)
    }

    private fun cut(c: Canvas, l: CutLayer, b: RectF, page: Page, shots: Map<Long, Shot>, list: List<Layer>) {
        val s = page.photos.getOrNull(l.slot)?.let { shots[it] } ?: return
        val cut = s.cut; val box = s.cutBox
        if (l.over != null) {
            if (cut == null) return
            val base = list.first { it.key == l.over } as PhotoLayer
            val d = inner(base)
            bitmap(c, cut, crop(s, d, base, page), d, page.gray[base.key] ?: base.gray)
            return
        }
        val gray = page.gray[l.key] ?: false
        if (cut == null || box == null) { // sem recorte: vira uma foto normal, sem estragar a página
            val d = RectF(max(b.left, 40f), max(b.top, 60f), min(b.right, 960f), b.bottom - 80f)
            bitmap(c, s.bitmap, crop(s, d, PhotoLayer(l.key, l.slot, d), page), d, gray)
            return
        }
        // a pessoa ocupa a altura toda da caixa e fica apoiada embaixo
        val k = max(b.height() / box.height(), b.width() * 0.8f / box.width())
        val w = box.width() * k; val h = box.height() * k
        val d = RectF(b.centerX() - w / 2, b.top, b.centerX() + w / 2, b.top + h)
        bitmap(c, cut, RectF(box), d, gray)
    }

    fun export(page: Page, shots: Map<Long, Shot>, f: Format): Bitmap {
        val out = Bitmap.createBitmap(f.w, f.h, Bitmap.Config.ARGB_8888)
        draw(Canvas(out), page, shots, f.w.toFloat(), f.units)
        return out
    }

    /** Qual peça está embaixo do dedo (x, y em unidades de 1000). */
    fun hit(page: Page, units: Float, shots: Map<Long, Shot>, x: Float, y: Float): Layer? = layers(page, units, shots).lastOrNull { l ->
        if (l.key in page.hidden || l is BackLayer || l is CutLayer && l.over != null) return@lastOrNull false
        val b = placed(l, page)
        val p = floatArrayOf(x, y)
        Matrix().apply { setRotate(-l.angle, b.centerX(), b.centerY()) }.mapPoints(p)
        b.contains(p[0], p[1])
    }
}
