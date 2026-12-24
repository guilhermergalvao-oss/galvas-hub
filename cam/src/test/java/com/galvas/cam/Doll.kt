package com.galvas.cam

import android.content.Context
import android.graphics.*
import com.galvas.cam.core.Body
import com.galvas.cam.core.Guide
import com.galvas.cam.core.Frame
import com.galvas.cam.media.Photos
import com.galvas.cam.post.*

/** Bonecos desenhados no lugar de fotos de gente: dá para saber exatamente onde está cada parte do corpo. */
class Doll(val cx: Float, val feet: Float, val height: Float, val shirt: Int, val lean: Float = 0f, val armsUp: Boolean = false) {
    fun body(): Body {
        val h = height; val top = feet - h
        fun p(x: Float, y: Float) = cx + x * h + lean * (1 - y) * h to top + y * h
        val arm = if (armsUp) listOf(p(-.17f, .10f), p(.17f, .10f), p(-.16f, -.02f), p(.16f, -.02f)) else listOf(p(-.15f, .34f), p(.15f, .34f), p(-.17f, .48f), p(.17f, .48f))
        val l = listOf(p(0f, .08f), p(-.105f, .19f), p(.105f, .19f)) + arm + listOf(p(-.06f, .50f), p(.06f, .50f), p(-.075f, .73f), p(.075f, .73f), p(-.08f, .95f), p(.08f, .95f))
        return Body(FloatArray(Body.N) { l[it].first }, FloatArray(Body.N) { l[it].second }, BooleanArray(Body.N) { true })
    }
    fun draw(c: Canvas) {
        val b = body(); val h = height; val skin = 0xFFB9805A.toInt()
        fun line(i: Int, j: Int, w: Float, col: Int) = c.drawLine(b.x[i], b.y[i], b.x[j], b.y[j], Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; strokeWidth = w * h; strokeCap = Paint.Cap.ROUND })
        val jeans = 0xFF46587A.toInt()
        line(Body.HL, Body.KL, .085f, jeans); line(Body.KL, Body.AL, .07f, jeans); line(Body.HR, Body.KR, .085f, jeans); line(Body.KR, Body.AR, .07f, jeans)
        for (i in listOf(Body.AL, Body.AR)) c.drawRoundRect(RectF(b.x[i] - .05f * h, b.y[i], b.x[i] + .05f * h, b.y[i] + .05f * h), 9f, 9f, Paint().apply { color = Color.WHITE })
        c.drawPath(Path().apply { moveTo(b.x[1] - .03f * h, b.y[1]); lineTo(b.x[2] + .03f * h, b.y[2]); lineTo(b.x[8] + .045f * h, b.y[8] + .02f * h); lineTo(b.x[7] - .045f * h, b.y[7] + .02f * h); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shirt })
        for ((s, e, w) in listOf(Triple(1, 3, 5), Triple(2, 4, 6))) { line(e, w, .042f, skin); line(s, e, .06f, shirt) }
        line(0, 0, .05f, skin); c.drawRect(b.x[0] - .025f * h, b.y[0], b.x[0] + .025f * h, b.y[1], Paint().apply { color = skin })
        c.drawOval(RectF(b.x[0] - .058f * h, b.y[0] - .08f * h, b.x[0] + .058f * h, b.y[0] + .07f * h), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = skin })
        c.drawArc(RectF(b.x[0] - .066f * h, b.y[0] - .09f * h, b.x[0] + .066f * h, b.y[0] + .05f * h), 180f, 180f, true, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A1D17.toInt() })
    }
    fun face(w: Int, h: Int) = body().let { RectF((it.x[0] - .06f * height) / w, (it.y[0] - .07f * height) / h, (it.x[0] + .06f * height) / w, (it.y[0] + .07f * height) / h) }
}

/** Uma cena: parede de tijolo, chão e bonecos. */
class Scene(val dolls: List<Doll>, val w: Int = 600, val h: Int = 800, wall: Int = 0xFFB9A48F.toInt()) {
    private fun empty() = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val back = empty().also { val c = Canvas(it); c.drawColor(wall)
        val g = Paint().apply { color = 0x30000000; strokeWidth = 3f }; val rnd = java.util.Random(4)
        for (r in 0..16) { val y = r * 40f; c.drawLine(0f, y, w.toFloat(), y, g); for (x in 0..8) { val px = x * 90f + (r % 2) * 45f; c.drawLine(px, y, px, y + 40, g); c.drawRect(px, y, px + 90, y + 40, Paint().apply { color = Color.argb(rnd.nextInt(26), 90, 40, 10) }) } }
        c.drawRect(0f, h * .82f, w.toFloat(), h.toFloat(), Paint().apply { color = 0xFF77736F.toInt() }) }
    val photo: Bitmap = back.copy(Bitmap.Config.ARGB_8888, true).also { b -> dolls.forEach { it.draw(Canvas(b)) } }
    private fun only(l: List<Doll>) = empty().also { b -> l.forEach { it.draw(Canvas(b)) } }
    val all by lazy { Piece.of(only(dolls)) }
    val each by lazy { if (dolls.size < 2) emptyList() else dolls.map { Piece.of(only(listOf(it)))!! } }
    fun shot(id: Long): Shot {
        val (px, sh) = Photos.pixels(photo, 48); val s = Guide.findSubject(Frame.fromArgb(px, 48, sh))
        return Shot(id, photo, px, s?.cx ?: 0.5f, s?.cy ?: 0.5f, s?.confidence ?: 0f, s?.let { it.h * sh / (it.w * 48f) } ?: 1f, dolls.map { it.face(w, h) }).apply {
            cut = all; people = each; cutTried = true; if (dolls.isNotEmpty()) bodies[-1] = dolls[0].body(); dolls.forEachIndexed { i, d -> bodies[i] = d.body() }
        }
    }
}

/** Visão de mentira: reconhece a cena pela cor média e devolve o recorte certo. */
class DollVision(private val scenes: List<Scene>) : Vision {
    private fun find(b: Bitmap) = scenes.filter { it.w * b.height == it.h * b.width }.minByOrNull { s -> (0 until 400).sumOf { i -> val u = (i % 20 + .5f) / 20; val v = (i / 20 + .5f) / 20; val p = b.getPixel((u * b.width).toInt(), (v * b.height).toInt()); val q = s.photo.getPixel((u * s.w).toInt(), (v * s.h).toInt()); listOf(0, 8, 16).sumOf { kotlin.math.abs((p shr it and 255) - (q shr it and 255)) } } }
    override suspend fun cut(ctx: Context, src: Bitmap, faces: List<RectF>): People? = find(src)?.let { s -> s.all?.let { People(it, s.each) } }
    override suspend fun body(src: Bitmap): Body? = find(src)?.dolls?.firstOrNull()?.body()
}

/** Look montado: camiseta, calça e tênis sobre fundo claro. */
fun lookPhoto(): Bitmap = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888).also { b ->
    val c = Canvas(b); c.drawColor(0xFFE4E5DF.toInt()); fun p(col: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col }
    c.drawPath(Path().apply { moveTo(200f, 60f); lineTo(260f, 80f); lineTo(340f, 80f); lineTo(400f, 60f); lineTo(500f, 160f); lineTo(450f, 210f); lineTo(400f, 170f); lineTo(400f, 360f); lineTo(200f, 360f); lineTo(200f, 170f); lineTo(150f, 210f); lineTo(100f, 160f); close() }, p(0xFF1F7A4C.toInt()))
    c.drawRect(200f, 230f, 400f, 262f, p(0xFFF2C12E.toInt()))
    c.drawPath(Path().apply { moveTo(300f, 400f); lineTo(470f, 400f); lineTo(520f, 780f); lineTo(410f, 780f); lineTo(385f, 500f); lineTo(360f, 780f); lineTo(250f, 780f); close() }, p(0xFF2B2B33.toInt()))
    c.drawRoundRect(RectF(60f, 760f, 135f, 820f), 20f, 20f, p(0xFFD4761C.toInt())); c.drawRoundRect(RectF(130f, 770f, 215f, 830f), 20f, 20f, p(0xFFD4761C.toInt()))
}
