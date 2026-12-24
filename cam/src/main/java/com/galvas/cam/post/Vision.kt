package com.galvas.cam.post

import android.content.Context
import android.graphics.*
import android.media.FaceDetector
import com.galvas.cam.core.*
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class People(val all: Piece, val each: List<Piece>)

/** Os "olhos" do criador de posts. É uma interface para os testes usarem um de mentira. */
interface Vision {
    suspend fun cut(ctx: Context, src: Bitmap, faces: List<RectF>): People?
    suspend fun body(src: Bitmap): Body?
}

/** Rostos pelo detector antigo do Android: não baixa nada. */
fun findFaces(b: Bitmap): List<RectF> = runCatching {
    val w = 480; val h = b.height * w / b.width
    val small = Bitmap.createScaledBitmap(b, w, h, true).copy(Bitmap.Config.RGB_565, false)
    val found = arrayOfNulls<FaceDetector.Face>(6)
    val n = FaceDetector(w, h, 6).findFaces(small, found)
    (0 until n).mapNotNull { found[it] }.filter { it.confidence() > 0.51f }.map { f ->
        val m = PointF().also(f::getMidPoint); val e = f.eyesDistance()
        RectF((m.x - e * 1.2f) / w, (m.y - e * 1.5f) / h, (m.x + e * 1.2f) / w, (m.y + e * 1.9f) / h)
    }.sortedBy { it.left }
}.getOrDefault(emptyList())

/** Recorte (Google Play) e pose (dentro do app). Os dois rodam no próprio celular: a foto não vai para a internet. */
object PhoneVision : Vision {
    private val segmenter by lazy {
        SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundBitmap()
                .enableMultipleSubjects(SubjectSegmenterOptions.SubjectResultOptions.Builder().enableSubjectBitmap().build()).build(),
        )
    }
    private val poser by lazy { PoseDetection.getClient(PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE).build()) }

    private class Result(val ok: Boolean, val fg: Bitmap? = null, val each: List<Triple<Bitmap, Int, Int>> = emptyList())

    private suspend fun once(src: Bitmap): Result = suspendCancellableCoroutine { c ->
        try {
            segmenter.process(InputImage.fromBitmap(src, 0))
                .addOnSuccessListener { r -> if (c.isActive) c.resume(Result(true, r.foregroundBitmap, r.subjects.mapNotNull { s -> s.bitmap?.let { Triple(it, s.startX, s.startY) } })) }
                .addOnFailureListener { if (c.isActive) c.resume(Result(false)) }
        } catch (e: Exception) { if (c.isActive) c.resume(Result(false)) }
    }

    override suspend fun cut(ctx: Context, src: Bitmap, faces: List<RectF>): People? {
        // na primeira vez o Google Play ainda baixa o recorte: pede e tenta de novo por ~40 segundos
        var asked = false
        val r = withTimeoutOrNull(60_000) {
            repeat(9) {
                val r = once(src)
                if (r.ok) return@withTimeoutOrNull r
                if (!asked) {
                    asked = true
                    runCatching { ModuleInstall.getClient(ctx).installModules(ModuleInstallRequest.newBuilder().addApi(segmenter).build()) }
                }
                delay(4500)
            }
            null
        } ?: return null
        return withContext(Dispatchers.Default) {
            val fg = r.fg ?: return@withContext null
            val all = Piece.of(fg) ?: return@withContext null
            val total = src.width * src.height
            val each = r.each.mapNotNull { (b, x, y) -> Piece.of(b, x, y, 0.012f, total) }
            People(all, Crowd.divide(all, each, faces, src.width, src.height))
        }
    }

    override suspend fun body(src: Bitmap): Body? = suspendCancellableCoroutine { c ->
        try {
            poser.process(InputImage.fromBitmap(src, 0)).addOnSuccessListener { p ->
                fun at(id: Int) = p.getPoseLandmark(id)
                val pairs = listOf(
                    PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER, PoseLandmark.LEFT_ELBOW to PoseLandmark.RIGHT_ELBOW, PoseLandmark.LEFT_WRIST to PoseLandmark.RIGHT_WRIST,
                    PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP, PoseLandmark.LEFT_KNEE to PoseLandmark.RIGHT_KNEE, PoseLandmark.LEFT_ANKLE to PoseLandmark.RIGHT_ANKLE,
                )
                val a = at(PoseLandmark.LEFT_SHOULDER); val b = at(PoseLandmark.RIGHT_SHOULDER); val n = at(PoseLandmark.NOSE)
                if (a == null || b == null || n == null) { if (c.isActive) c.resume(null); return@addOnSuccessListener }
                // de costas, a esquerda da pessoa fica na esquerda da imagem
                val flip = a.position.x > b.position.x
                val pts = listOf(n) + pairs.flatMap { (l, r) -> val x = at(l); val y = at(r); if (flip) listOf(y, x) else listOf(x, y) }
                fun ok(l: PoseLandmark?) = l != null && l.inFrameLikelihood > 0.55f
                val body = Body(FloatArray(Body.N) { pts[it]?.position?.x ?: 0f }, FloatArray(Body.N) { pts[it]?.position?.y ?: 0f }, BooleanArray(Body.N) { ok(pts[it]) })
                if (c.isActive) c.resume(body.takeIf { it.usable })
            }.addOnFailureListener { if (c.isActive) c.resume(null) }
        } catch (e: Exception) { if (c.isActive) c.resume(null) }
    }
}

/** Separa quem saiu junto no mesmo recorte. */
object Crowd {
    fun divide(all: Piece, each: List<Piece>, faces: List<RectF>, w: Int, h: Int): List<Piece> {
        val big = each.maxOfOrNull { it.box.width() * it.box.height() } ?: 0
        val base = each.filter { it.box.width() * it.box.height() > big * 0.18f }.ifEmpty { listOf(all) }
        val out = base.flatMap { p ->
            val f = faces.map { it.centerX() * w to it.centerY() * h }.filter { (x, y) -> p.box.contains(x.toInt(), y.toInt()) }.map { it.first - p.box.left }.sorted()
            if (f.size < 2) listOf(p) else slice(p, f)
        }.sortedBy { it.box.centerX() }
        return if (out.size < 2) emptyList() else out
    }

    private fun slice(p: Piece, heads: List<Float>): List<Piece> {
        val w = p.bitmap.width; val h = p.bitmap.height; val px = IntArray(w * h); p.bitmap.getPixels(px, 0, w, 0, 0, w, h)
        val sc = max(1, w / 240); val sw = w / sc; val sh = h / sc
        val cuts = heads.zipWithNext { a, b -> Split.seam({ x, y -> px[y * sc * w + x * sc] ushr 24 }, sw, sh, (a / sc).toInt(), (b / sc).toInt()) }
        return (0..cuts.size).mapNotNull { i ->
            val o = IntArray(w * h)
            for (y in 0 until h) {
                val yy = (y / sc).coerceAtMost(sh - 1)
                val l = if (i == 0) 0 else cuts[i - 1][yy] * sc; val r = if (i == cuts.size) w else cuts[i][yy] * sc
                if (r > l) System.arraycopy(px, y * w + l, o, y * w + l, r - l)
            }
            Piece.of(Bitmap.createBitmap(o, w, h, Bitmap.Config.ARGB_8888), p.box.left, p.box.top)
        }
    }
    private fun max(a: Int, b: Int) = if (a > b) a else b
}

/** Trabalhos pesados com imagens: apagar pessoa, separar e vestir roupas. */
object Craft {
    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    /** A foto sem a pessoa [who], completando o fundo com pedaços da própria foto. [stay]: quem continua nela. */
    fun erase(src: Bitmap, who: Piece, stay: List<Piece> = emptyList()): Bitmap {
        val w = src.width; val h = src.height
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // engorda um pouco: sobra de contorno e sombra denuncia a colagem
        Canvas(mask).drawBitmap(who.mark(2.2f), null, who.grown(RectF(who.box)), Paint(Paint.FILTER_BITMAP_FLAG))
        // quem fica não pode ser apagado pela sobra
        stay.forEach { Canvas(mask).drawBitmap(it.bitmap, null, it.box, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }) }
        val cover = pixels(mask)
        val k = min(1f, 230f / maxOf(w, h)); val sw = (w * k).toInt().coerceAtLeast(24); val sh = (h * k).toInt().coerceAtLeast(24)
        val small = pixels(Bitmap.createScaledBitmap(src, sw, sh, true))
        val hole = BooleanArray(sw * sh)
        for (y in 0 until h) for (x in 0 until w) if (cover[y * w + x] ushr 24 > 4) hole[(y * sh / h) * sw + x * sw / w] = true
        // uma pessoa que ocupa quase tudo não deixa de onde copiar
        if (hole.count { it } > hole.size * 0.86f) return src
        val ban = if (stay.isEmpty()) null else {
            val b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888); Canvas(b).apply { scale(sw / w.toFloat(), sh / h.toFloat()); stay.forEach { p -> drawBitmap(p.mark(1.2f), null, p.grown(RectF(p.box)), null) } }
            pixels(b).let { px -> BooleanArray(sw * sh) { px[it] ushr 24 > 20 } }
        }
        val map = Fill.solve(small, sw, sh, hole, ban)
        return Bitmap.createBitmap(Fill.apply(pixels(src), w, h, map, sw, sh) { cover[it] ushr 24 }, w, h, Bitmap.Config.ARGB_8888)
    }
    private fun min(a: Float, b: Float) = if (a < b) a else b

    /** Separa as peças de uma foto de look sobre fundo liso. Vazio se o fundo não for liso. */
    fun pieces(src: Bitmap): List<Pair<Piece, Wear>> {
        val w = src.width; val h = src.height; val k = min(1f, 420f / maxOf(w, h)); val sw = (w * k).toInt(); val sh = (h * k).toInt()
        val (id, n) = Split.flat(pixels(Bitmap.createScaledBitmap(src, sw, sh, true)), sw, sh)
        if (n == 0 || id.count { it > 0 } > id.size * 0.85f) return emptyList()
        val big = pixels(src)
        val list = (1..n).mapNotNull { j ->
            // máscara macia no tamanho da foto: o Canvas suaviza ao aumentar
            val m = Bitmap.createBitmap(IntArray(sw * sh) { if (id[it] == j) -1 else 0xFFFFFF }, sw, sh, Bitmap.Config.ARGB_8888)
            val up = pixels(Bitmap.createScaledBitmap(m, w, h, true))
            // aperta a borda para não levar o fundo junto
            val o = IntArray(w * h) { i -> val a = (((up[i] ushr 24) - 195) * 5).coerceIn(0, 255); (a shl 24) or (big[i] and 0xFFFFFF) }
            Piece.of(Bitmap.createBitmap(o, w, h, Bitmap.Config.ARGB_8888), minShare = 0.002f)
        }.sortedByDescending { it.box.width() * it.box.height() }.take(7)
        val area = list.firstOrNull()?.let { it.box.width().toFloat() * it.box.height() / (w * h) } ?: return emptyList()
        return list.map { p -> p to Dress.guess(p.box.left / w.toFloat(), p.box.top / h.toFloat(), p.box.right / w.toFloat(), p.box.bottom / h.toFloat(), p.box.width(), p.box.height(), area) }
    }

    /** Só a roupa de uma pessoa: tira a cabeça e o que tem cor de pele. */
    fun clothes(src: Bitmap, who: Piece, body: Body): Piece? {
        val w = who.bitmap.width; val h = who.bitmap.height; val px = pixels(who.bitmap); val b = body.moved(-who.box.left.toFloat(), -who.box.top.toFloat())
        val ux = (b.x[Body.HL] + b.x[Body.HR] - b.x[Body.SL] - b.x[Body.SR]) / 2 / b.torso; val uy = (b.y[Body.HL] + b.y[Body.HR] - b.y[Body.SL] - b.y[Body.SR]) / 2 / b.torso
        val nx = (b.x[Body.SL] + b.x[Body.SR]) / 2 - ux * b.torso * 0.13f; val ny = (b.y[Body.SL] + b.y[Body.SR]) / 2 - uy * b.torso * 0.13f
        // cor da pele: média em volta do nariz
        var r = 0; var g = 0; var bl = 0; var n = 0; val q = (b.shoulders * 0.09f).toInt()
        for (y in (b.y[0] - q).toInt()..(b.y[0] + q).toInt()) for (x in (b.x[0] - q).toInt()..(b.x[0] + q).toInt()) if (x in 0 until w && y in 0 until h) { val p = px[y * w + x]; if (p ushr 24 > 128) { r += p shr 16 and 255; g += p shr 8 and 255; bl += p and 255; n++ } }
        val sum = (r + g + bl).coerceAtLeast(1).toFloat(); val sr = r / sum; val sg = g / sum
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; val p = px[i]; if (p ushr 24 == 0) continue
            val head = (x - nx) * ux + (y - ny) * uy < 0
            val s = ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255)).toFloat()
            val skin = n > 0 && s > 60 && kotlin.math.abs((p shr 16 and 255) / s - sr) < 0.022f && kotlin.math.abs((p shr 8 and 255) / s - sg) < 0.014f && s > sum / n * 0.55f
            if (head || skin && s < sum / n * 1.3f) px[i] = 0
        }
        return Piece.of(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888), who.box.left, who.box.top, 0.01f, src.width * src.height)
    }

    /** Veste a peça no corpo: o resultado tem o tamanho da foto da pessoa e fica transparente em volta. */
    fun wear(g: Garment, body: Body, w: Int, h: Int): Bitmap {
        val p = g.piece; val pw = p.bitmap.width; val ph = p.bitmap.height
        val warp = if (g.worn != null) {
            val s = g.worn.moved(-p.box.left.toFloat(), -p.box.top.toFloat())
            val i = (1 until Body.N).filter { s.ok[it] && body.ok[it] }
            Warp(FloatArray(i.size) { s.x[i[it]] }, FloatArray(i.size) { s.y[i[it]] }, FloatArray(i.size) { body.x[i[it]] }, FloatArray(i.size) { body.y[i[it]] })
        } else { val px = pixels(p.bitmap); Dress.warp(g.kind, pw, ph, body) { x, y -> px[y * pw + x] ushr 24 > 90 } }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmapMesh(p.bitmap, 24, 32, warp.mesh(pw, ph, 24, 32), 0, null, 0, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }
}
