package com.galvas.cam.post

import android.content.Context
import android.graphics.*
import com.galvas.cam.core.fitBody
import kotlin.math.max
import kotlin.math.min

/** Lugar final de uma peça: caixa e giro. */
class Spot(val box: RectF, val angle: Float) {
    fun local(x: Float, y: Float): PointF { val p = floatArrayOf(x, y); Matrix().apply { setRotate(-angle, box.centerX(), box.centerY()) }.mapPoints(p); return PointF(p[0], p[1]) }
}

/** Desenha uma página. O mesmo código faz a prévia na tela e a imagem final, então o que se vê é o que sai. */
class Renderer(ctx: Context) {
    val stickers = Stickers(ctx)
    private val grayFilter = ColorMatrixColorFilter(ColorMatrix().apply {
        setSaturation(0f); postConcat(ColorMatrix(floatArrayOf(1.12f, 0f, 0f, 0f, -12f, 0f, 1.12f, 0f, 0f, -12f, 0f, 0f, 1.12f, 0f, -12f, 0f, 0f, 0f, 1f, 0f)))
    })

    /** Todas as peças, de trás para a frente, já na ordem que a pessoa escolheu. */
    fun layers(page: Page, h: Float, shots: Map<Long, Shot>): List<Layer> {
        val kit = Kit(page, h, shots) { s, r ->
            val full = RectF(0f, 0f, 1000f, h); map(r, crop(s, full, page.adjust["foto1"]), full)
        }
        val list = Templates.byId(page.template).build(kit) + page.extras.mapNotNull { extra(it, kit, shots) }
        if (page.order.isEmpty()) return list
        val at = page.order.withIndex().associate { it.value to it.index }
        // o que a ordem não conhece (peça recém-adicionada) fica na frente
        return list.sortedBy { if (it is BackLayer) -1 else at[it.key] ?: Int.MAX_VALUE }
    }

    private fun extra(e: Extra, k: Kit, shots: Map<Long, Shot>): Layer? {
        val cy = k.h * 0.5f; val pic = Pic(-1, e.photo).takeIf { e.photo in shots }
        return when (e.kind) {
            Extra.Kind.Sticker -> { val d = Decals.byId(e.sticker); if (d.width >= 1000f) k.decal(e.sticker, e.key, k.full(), photo = pic) else k.decal(e.sticker, e.key, 500f, cy, d.width, photo = pic) }
            Extra.Kind.Photo -> shots[e.photo]?.let { s -> val w = if (s.aspect > 1) 560f else 420f; PhotoLayer(e.key, pic, RectF(500 - w / 2, cy - w / s.aspect / 2, 500 + w / 2, cy + w / s.aspect / 2), shadow = true, name = "Foto extra") }
            Extra.Kind.Cut -> shots[e.photo]?.let { CutLayer(e.key, pic, RectF(200f, cy - 380f, 800f, cy + 380f), name = "Recorte extra", fit = true) }
        }
    }

    private fun map(r: RectF, from: RectF, to: RectF): RectF { val kx = to.width() / from.width(); val ky = to.height() / from.height(); return RectF(to.left + (r.left - from.left) * kx, to.top + (r.top - from.top) * ky, to.left + (r.right - from.left) * kx, to.top + (r.bottom - from.top) * ky) }

    fun shotOf(l: Layer, shots: Map<Long, Shot>) = l.photo?.let { shots[it.id] }
    fun pieceOf(l: Layer, page: Page, shots: Map<Long, Shot>) = shotOf(l, shots)?.let { it.piece(page.who[it.id] ?: -1) }

    /** Caixa da peça antes e depois dos ajustes feitos com o dedo. */
    fun spot(l: Layer, page: Page, shots: Map<Long, Shot>, list: List<Layer>): Spot {
        var b = RectF(l.box); var angle = l.angle
        if (l is CutLayer) pieceOf(l, page, shots)?.let { p ->
            val s = shotOf(l, shots)!!
            val base = list.firstOrNull { it.key == (l.over ?: "foto1") } as? PhotoLayer
            if (l.over != null && base != null) {
                val bs = spot(base, page, shots, list); val d = inner(base, bs.box, page)
                b = map(RectF(p.box), crop(s, d, page.adjust[base.key], base), d); angle += bs.angle
                // a foto de baixo foi girada: o recorte gira em volta do centro dela
                if (bs.angle != 0f) { val q = floatArrayOf(b.centerX(), b.centerY()); Matrix().apply { setRotate(bs.angle, bs.box.centerX(), bs.box.centerY()) }.mapPoints(q); b.offset(q[0] - b.centerX(), q[1] - b.centerY()) }
            } else if (l.replace && base != null) replaced(l, base, p, s, page, shots, list)?.let { b = it }
            else {
                val pw = p.box.width().toFloat(); val ph = p.box.height().toFloat()
                val k = if (l.fit) min(b.width() / pw, b.height() / ph) else max(b.height() / ph, b.width() * 0.8f / pw)
                val t = if (l.fit) b.bottom - ph * k else b.top
                b = RectF(b.centerX() - pw * k / 2, t, b.centerX() + pw * k / 2, t + ph * k)
            }
        }
        if (l is BackLayer) return Spot(b, 0f)
        val a = page.adjust[l.key] ?: return Spot(b, angle)
        val w = b.width() * a.size; val h = b.height() * a.size; val cx = b.centerX() + a.dx; val cy = b.centerY() + a.dy
        return Spot(RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), angle + a.turn)
    }

    /** Onde eu entro na referência: pelos pontos do corpo se os dois têm; senão, pela caixa da pessoa. */
    private fun replaced(l: CutLayer, base: PhotoLayer, me: Piece, s: Shot, page: Page, shots: Map<Long, Shot>, list: List<Layer>): RectF? {
        val ref = shotOf(base, shots) ?: return null; val t = base.without ?: -1; val there = ref.piece(t) ?: return null
        val bs = spot(base, page, shots, list); val d = inner(base, bs.box, page); val c = crop(ref, d, page.adjust[base.key], base)
        val f = ref.bodies[t]?.let { rb -> s.bodies[page.who[s.id] ?: -1]?.let { fitBody(it, rb) } }
        val h = there.box.height().toFloat()
        val r = if (f != null && me.box.height() * f[0] in h * 0.5f..h * 2f) RectF(me.box.left * f[0] + f[1], me.box.top * f[0] + f[2], me.box.right * f[0] + f[1], me.box.bottom * f[0] + f[2])
        else if (faceOf(ref, there) != null && faceOf(s, me) != null) {
            // selfie: alinha pelo rosto
            val a = faceOf(s, me)!!; val b = faceOf(ref, there)!!; val q = b.height() / a.height()
            RectF(b.centerX() - (a.centerX() - me.box.left) * q, b.centerY() - (a.centerY() - me.box.top) * q, b.centerX() + (me.box.right - a.centerX()) * q, b.centerY() + (me.box.bottom - a.centerY()) * q)
        } else { val w = h * me.box.width() / me.box.height(); RectF(there.box.exactCenterX() - w / 2, there.box.top.toFloat(), there.box.exactCenterX() + w / 2, there.box.bottom.toFloat()) }
        // as duas fotos cortam o corpo embaixo: aumenta um pouco e, se faltar, desce, para o meu corte não aparecer flutuando
        if (me.box.bottom >= s.bitmap.height * 0.985f && there.box.bottom >= ref.bitmap.height * 0.985f && r.bottom < there.box.bottom) {
            val q = ((there.box.bottom - r.top) / r.height()).coerceAtMost(1.35f); val cx = r.centerX(); val w = r.width() * q
            r.set(cx - w / 2, r.top, cx + w / 2, r.top + r.height() * q); r.offset(0f, there.box.bottom - r.bottom)
        }
        return map(r, c, d)
    }
    private fun faceOf(s: Shot, p: Piece) = s.faces.map { RectF(it.left * s.bitmap.width, it.top * s.bitmap.height, it.right * s.bitmap.width, it.bottom * s.bitmap.height) }.filter { p.box.contains(it.centerX().toInt(), it.centerY().toInt()) }.maxByOrNull { it.height() }

    /** Espaço da foto sem a moldura. */
    fun inner(l: PhotoLayer, b: RectF, page: Page): RectF {
        val k = page.adjust[l.key]?.size ?: 1f
        if (l.phone) return RectF(b).apply { inset(b.height() * 0.055f, b.height() * 0.055f) }
        return RectF(b.left + l.border * k, b.top + l.border * k, b.right - l.border * k, b.bottom - l.bottomBorder * k)
    }

    /** Pedaço da foto que aparece no espaço [d], centrado no assunto. */
    fun crop(s: Shot, d: RectF, adj: Adjust?, l: PhotoLayer? = null): RectF {
        val st = l?.start; val a = adj ?: Adjust()
        val bw = s.bitmap.width.toFloat(); val bh = s.bitmap.height.toFloat()
        val k = max(d.width() / bw, d.height() / bh) * (if (l?.again == true) 1.8f else 1f) * a.zoom * (st?.zoom ?: 1f)
        val w = min(bw, d.width() / k); val h = min(bh, d.height() / k)
        val x = ((a.fx ?: st?.fx ?: s.fx) * bw - w / 2).coerceIn(0f, bw - w); val y = ((a.fy ?: st?.fy ?: s.fy) * bh - h / 2).coerceIn(0f, bh - h)
        return RectF(x, y, x + w, y + h)
    }

    /** Enquadramento de verdade da camada, contando as janelas (quebra-cabeça, celulares). */
    fun view(l: PhotoLayer, page: Page, shots: Map<Long, Shot>, list: List<Layer>): Pair<RectF, RectF>? {
        val s = shotOf(l, shots) ?: return null; val d = inner(l, spot(l, page, shots, list).box, page)
        val base = list.firstOrNull { it.key == "foto1" } as? PhotoLayer; val at = list.firstOrNull { it.key == l.window }
        if (l.window == null || base == null || at == null || base.photo?.id != l.photo?.id) return crop(s, d, page.adjust[l.key], l) to d
        val a = page.adjust[l.key]
        val bd = inner(base, spot(base, page, shots, list).box, page); val hole = if (at === l) d else spot(at, page, shots, list).box
        val c = map(hole, bd, crop(s, bd, page.adjust[base.key], base)); val z = l.lens * (a?.zoom ?: 1f)
        val w = c.width() / z; val h = c.height() / z
        val cx = a?.fx?.let { it * s.bitmap.width } ?: c.centerX(); val cy = a?.fy?.let { it * s.bitmap.height } ?: c.centerY()
        return RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2) to d
    }

    fun draw(c: Canvas, page: Page, shots: Map<Long, Shot>, width: Float, units: Float, selected: String? = null) {
        c.save(); c.scale(width / 1000f, width / 1000f); c.clipRect(0f, 0f, 1000f, units)
        c.drawColor(page.accent)
        val list = layers(page, units, shots)
        for (l in list) if (l.key !in page.hidden) {
            val s = spot(l, page, shots, list)
            c.save(); c.rotate(s.angle, s.box.centerX(), s.box.centerY())
            when (l) {
                is BackLayer -> l.draw?.invoke(stickers, c, s.box) ?: c.drawRect(s.box, Paint().apply { color = l.color })
                is PhotoLayer -> photo(c, l, s.box, page, shots, list)
                is CutLayer -> cut(c, l, s.box, page, shots, list)
                is StickerLayer -> l.draw(stickers, c, s.box)
            }
            c.restore()
        }
        selected?.let { key ->
            list.firstOrNull { it.key == key }?.let { l ->
                val s = spot(l, page, shots, list); val b = RectF(s.box); c.rotate(s.angle, b.centerX(), b.centerY())
                if (s.angle == 0f) { b.intersect(3f, 3f, 997f, units - 3f) } else b.inset(3f, 3f)
                c.drawRect(b, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 9f; alpha = 110 })
                c.drawRect(b, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD21F.toInt(); style = Paint.Style.STROKE; strokeWidth = 5f })
            }
        }
        c.restore()
    }

    private val smooth = Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
    private fun bitmap(c: Canvas, b: Bitmap, src: RectF, dst: RectF, gray: Boolean) {
        val m = Matrix().apply { setRectToRect(src, dst, Matrix.ScaleToFit.FILL) }
        c.save(); c.clipRect(dst); c.drawBitmap(b, m, Paint(smooth).apply { if (gray) colorFilter = grayFilter }); c.restore()
    }

    /** A foto com as pessoas certas: sem quem foi apagado, ou só com quem foi escolhido. */
    private fun picture(l: PhotoLayer, s: Shot, page: Page): Bitmap {
        val only = page.who[s.id]
        return l.without?.let { s.clean[it] } ?: only?.let { s.clean[100 + it] } ?: s.bitmap
    }

    private fun photo(c: Canvas, l: PhotoLayer, b: RectF, page: Page, shots: Map<Long, Shot>, list: List<Layer>) {
        val frame = Paint(smooth).apply { color = l.borderColor; if (l.shadow) setShadowLayer(26f, 0f, 12f, 0x80000000.toInt()) }
        val d = inner(l, b, page)
        if (l.phone) {
            val r = b.height() * 0.17f; frame.color = 0xFF151414.toInt()
            c.drawRoundRect(b, r, r, frame); c.drawRoundRect(RectF(b).apply { inset(2f, 2f) }, r, r, Paint(smooth).apply { color = 0xFF8A8683.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f })
        } else if (l.border > 0 || l.shadow && l.shape == null) c.drawRect(b, frame.apply { if (l.border == 0f) color = 0xFF2E2A28.toInt() })
        val s = shotOf(l, shots); val clip = if (l.phone) Path().apply { addRoundRect(d, b.height() * 0.12f, b.height() * 0.12f, Path.Direction.CW) } else l.shape?.let { stickers.shape(it, d) }
        c.save(); clip?.let(c::clipPath)
        if (s == null) c.drawRect(d, Paint().apply { color = 0xFF2E2A28.toInt() })
        else view(l, page, shots, list)?.let { (src, dst) -> if (l.window != null) c.drawRect(d, Paint().apply { color = 0xFF151414.toInt() }); bitmap(c, picture(l, s, page), src, dst, page.gray[l.key] ?: l.gray) }
        c.restore()
        if (l.phone) c.drawRoundRect(RectF(d.left + b.height() * 0.05f, d.centerY() - b.height() * 0.11f, d.left + b.height() * 0.105f, d.centerY() + b.height() * 0.11f), 20f, 20f, Paint(smooth).apply { color = 0xFF050505.toInt() })
    }

    private fun tinted(c: Canvas, p: Piece, pct: Float, rough: Boolean, r: RectF, color: Int) =
        c.drawBitmap(p.mark(pct, rough), null, p.grown(r), Paint(smooth).apply { colorFilter = PorterDuffColorFilter(color or 0xFF000000.toInt(), PorterDuff.Mode.SRC_IN); alpha = color ushr 24 })

    private fun cut(c: Canvas, l: CutLayer, b: RectF, page: Page, shots: Map<Long, Shot>, list: List<Layer>) {
        val s = shotOf(l, shots) ?: return
        val gray = page.gray[l.key] ?: false
        val p = pieceOf(l, page, shots)
        if (p == null) { // sem recorte: vira uma foto normal, sem estragar a página
            if (l.over != null || l.replace) return
            val d = if (l.fit) RectF(b) else RectF(max(b.left, 40f), max(b.top, 60f), min(b.right, 960f), b.bottom - 80f)
            bitmap(c, s.bitmap, crop(s, d, null), d, gray); return
        }
        val base = list.firstOrNull { it.key == l.over } as? PhotoLayer
        val moved = page.adjust[l.key]?.let { it.dx != 0f || it.dy != 0f || it.size != 1f || it.turn != 0f } == true
        val g = gray || base != null && !l.grab && (page.gray[base.key] ?: base.gray)
        c.save()
        // colado na foto: não passa da moldura dela
        if (base != null && !moved && base.photo?.id == l.photo?.id) { val bs = spot(base, page, shots, list); if (bs.angle == 0f) c.clipRect(inner(base, bs.box, page)) }
        if (l.mirror) c.scale(-1f, 1f, b.centerX(), 0f)
        val whole = RectF(0f, 0f, p.bitmap.width.toFloat(), p.bitmap.height.toFloat())
        val ink = Paint(smooth).apply { if (g) colorFilter = grayFilter }
        if (l.shadow) { c.save(); c.translate(b.height() * 0.018f, b.height() * 0.022f); tinted(c, p, 0.8f, false, b, 0x50000000); c.restore() }
        when (page.fx[l.key] ?: l.fx) {
            Fx.Plain -> c.drawBitmap(p.bitmap, null, b, ink)
            Fx.Ghost -> c.drawBitmap(p.bitmap, null, b, ink.apply { alpha = 120 })
            Fx.Glow -> { tinted(c, p, 4.4f, true, b, 0xFFFFD21F.toInt()); tinted(c, p, 2.2f, true, b, 0xFFE3141C.toInt()); c.drawBitmap(p.bitmap, null, b, ink) }
            Fx.Comic -> { tinted(c, p, 1.1f, false, b, 0xFF100E0E.toInt()); c.drawBitmap(p.comic(), null, b, ink) }
            Fx.Slices -> slices(c, p, b, page.seed, ink)
        }
        c.restore()
    }

    /** Corta a pessoa em tiras tortas de papel, afastadas uma da outra. */
    private fun slices(c: Canvas, p: Piece, b: RectF, seed: Long, ink: Paint) {
        val rnd = java.util.Random(seed); val n = 6; val gap = b.height() * 0.03f
        val out = b.width() * 0.2f
        val ys = (0..n).map { i -> val y = b.top + b.height() * i / n; val t = b.height() * 0.045f * (if (i % 2 == 0) 1 else -1) * (0.6f + rnd.nextFloat() * 0.6f); y + t to y - t }
        fun edge(q: Path, i: Int, d: Float, back: Boolean) {
            val steps = 40; val r = java.util.Random(seed * 31 + i * 2 + if (d > 0) 1 else 0)
            val pts = (0..steps).map { j -> val f = j / steps.toFloat(); b.left - out + (b.width() + 2 * out) * f to ys[i].first + (ys[i].second - ys[i].first) * f + d + (r.nextFloat() - 0.5f) * b.height() * 0.007f }
            (if (back) pts.reversed() else pts).forEachIndexed { j, (x, y) -> if (j == 0 && !back) q.moveTo(x, y) else q.lineTo(x, y) }
        }
        for (i in 0 until n) {
            val strip = Path(); edge(strip, i, if (i == 0) -b.height() * 0.2f else gap / 2, false); edge(strip, i + 1, if (i == n - 1) b.height() * 0.2f else -gap / 2, true); strip.close()
            c.save(); c.translate((if (i % 2 == 0) 1 else -1) * b.width() * (0.015f + rnd.nextFloat() * 0.035f), 0f); c.clipPath(strip)
            c.drawBitmap(p.bitmap, null, b, ink)
            // beirada clara do papel rasgado, só em cima da pessoa
            c.clipRect(b); val layer = c.saveLayer(b, null); c.drawPath(strip, Paint(smooth).apply { color = 0xB3EFE9E0.toInt(); style = Paint.Style.STROKE; strokeWidth = b.height() * 0.018f })
            c.drawBitmap(p.bitmap, null, b, Paint(smooth).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }); c.restoreToCount(layer)
            c.restore()
        }
    }

    fun export(page: Page, shots: Map<Long, Shot>, f: Format): Bitmap {
        val out = Bitmap.createBitmap(f.w, f.h, Bitmap.Config.ARGB_8888)
        draw(Canvas(out), page, shots, f.w.toFloat(), f.units)
        return out
    }

    /** O toque pega nesta peça? Recorte só conta onde há pessoa, não no vazio em volta. */
    fun touches(l: Layer, page: Page, shots: Map<Long, Shot>, list: List<Layer>, x: Float, y: Float, loose: Boolean = false): Boolean {
        if (l.key in page.hidden || l is BackLayer) return false
        val s = spot(l, page, shots, list); val p = s.local(x, y)
        if (loose) return s.box.contains(p.x, p.y)
        if (l is CutLayer) {
            if (l.over != null && !l.grab && l.key !in page.adjust) return false
            val q = pieceOf(l, page, shots) ?: return l.over == null && s.box.contains(p.x, p.y)
            val u = (p.x - s.box.left) / s.box.width(); return q.solid(if (l.mirror) 1 - u else u, (p.y - s.box.top) / s.box.height())
        }
        // telas que cobrem tudo (câmera, rua) não podem roubar o toque
        if (l is StickerLayer && s.box.width() >= 990f && s.box.height() >= 990f) return false
        return s.box.contains(p.x, p.y)
    }

    /** Peças embaixo do dedo (x, y em unidades de 1000), da frente para trás. */
    fun hits(page: Page, units: Float, shots: Map<Long, Shot>, x: Float, y: Float): List<Layer> =
        layers(page, units, shots).let { list -> list.filter { touches(it, page, shots, list, x, y) }.reversed() }
}
