package com.galvas.cam.post

import android.graphics.Canvas
import android.graphics.RectF
import com.galvas.cam.core.Colors
import java.util.Random

/** De onde vem a foto de uma peça: o espaço na lista da página (-1 = peça extra) e qual foto. */
class Pic(val slot: Int, val id: Long)

/** Uma peça da montagem. As medidas usam largura 1000; a altura depende do formato. */
sealed class Layer { abstract val key: String; abstract val name: String; abstract val box: RectF; open val angle: Float = 0f; open val photo: Pic? = null }

class PhotoLayer(
    override val key: String, override val photo: Pic?, override val box: RectF,
    val gray: Boolean = false, val border: Float = 0f, val borderColor: Int = 0, val bottomBorder: Float = border,
    override val angle: Float = 0f, val shadow: Boolean = false,
    /** A mesma foto já aparece antes na página: entra mais de perto, como detalhe. */
    val again: Boolean = false,
    val shape: Shape? = null, val phone: Boolean = false,
    /** Janela: em vez de enquadrar sozinha, mostra o pedaço da foto "foto1" que está embaixo da peça [window]. [lens] aumenta. */
    val window: String? = null, val lens: Float = 1f,
    /** Enquadramento inicial, quando não é o assunto. */
    val start: Adjust? = null,
    /** Tira da foto: -1 = todas as pessoas, n = a pessoa n. null = nada. */
    val without: Int? = null,
    override val name: String = "Foto",
) : Layer()

/** Recorte sem fundo. Com [over] fica exatamente em cima da mesma pessoa na foto [over]; sem, fica solto dentro de [box]. */
class CutLayer(
    override val key: String, override val photo: Pic?, override val box: RectF, val over: String? = null,
    override val name: String = "Pessoa recortada", val fx: Fx = Fx.Plain, val mirror: Boolean = false, val shadow: Boolean = false,
    /** Aparece inteiro dentro da caixa, apoiado embaixo. Sem isso, ocupa a caixa toda e pode vazar. */
    val fit: Boolean = false,
    /** Dá para pegar com o dedo mesmo estando colado na foto (roupas). */
    val grab: Boolean = false,
    /** Entra no lugar da pessoa da referência que está em "foto1". */
    val replace: Boolean = false, override val angle: Float = 0f,
) : Layer()

class StickerLayer(
    override val key: String, override val name: String, override val box: RectF, override val angle: Float = 0f,
    val fields: List<Field> = emptyList(), override val photo: Pic? = null, val draw: Stickers.(Canvas, RectF) -> Unit,
) : Layer()

class BackLayer(override val key: String, override val box: RectF, val color: Int, val draw: (Stickers.(Canvas, RectF) -> Unit)? = null) : Layer() { override val name = "Fundo" }

/** O que um modelo recebe para se montar. */
class Kit(
    val page: Page, val h: Float, private val shots: Map<Long, Shot>,
    /** Converte um retângulo em pixels da foto do espaço n para o lugar dele na página, com a foto ocupando a página toda. */
    private val onPage: (Shot, RectF) -> RectF,
) {
    val rnd = Random(page.seed)
    val accent = page.accent
    fun vary(range: Float) = (rnd.nextFloat() - 0.5f) * 2 * range
    fun full() = RectF(0f, 0f, 1000f, h)
    fun id(slot: Int) = page.photos.getOrNull(slot)
    fun pic(slot: Int) = id(slot)?.let { Pic(slot, it) }
    fun shot(slot: Int) = id(slot)?.let { shots[it] }
    private fun who(slot: Int) = id(slot)?.let { page.who[it] } ?: -1

    /** Onde está a pessoa na página (caixa do recorte), ou um palpite. */
    fun person(slot: Int): RectF {
        val s = shot(slot) ?: return RectF(300f, h * 0.2f, 700f, h)
        s.piece(who(slot))?.let { return onPage(s, RectF(it.box)) }
        val p = onPage(s, RectF(s.fx * s.bitmap.width - 1, s.fy * s.bitmap.height - 1, s.fx * s.bitmap.width + 1, s.fy * s.bitmap.height + 1))
        return RectF(p.centerX() - 220, p.centerY() - 260, p.centerX() + 220, h)
    }
    /** A cabeça: rosto encontrado ou, sem ele, o topo do recorte. */
    fun head(slot: Int): RectF {
        val b = person(slot); val s = shot(slot)
        s?.faces?.map { f -> onPage(s, RectF(f.left * s.bitmap.width, f.top * s.bitmap.height, f.right * s.bitmap.width, f.bottom * s.bitmap.height)) }
            ?.filter { b.contains(it.centerX(), it.centerY()) }?.maxByOrNull { it.width() }?.let { return it }
        val p = s?.piece(who(slot)); var cx = b.centerX()
        if (p != null) {
            val bmp = p.bitmap; var sum = 0L; var n = 0
            for (y in 0 until maxOf(1, bmp.height / 14) step 2) for (x in 0 until bmp.width step 3) if (bmp.getPixel(x, y) ushr 24 > 100) { sum += x; n++ }
            if (n > 0) cx = b.left + b.width() * (sum.toFloat() / n) / bmp.width
        }
        val w = minOf(b.width() * 0.5f, b.height() * 0.17f).coerceAtLeast(60f)
        return RectF(cx - w / 2, b.top + w * 0.08f, cx + w / 2, b.top + w * 1.35f)
    }
    /** true se há mais espaço livre à direita da pessoa. */
    fun freeRight(slot: Int) = person(slot).centerX() <= 520f

    fun photo(key: String, slot: Int, box: RectF, gray: Boolean = false, border: Float = 0f, borderColor: Int = 0, bottomBorder: Float = border, angle: Float = 0f, shadow: Boolean = false, without: Int? = null) =
        PhotoLayer(key, pic(slot), box, gray, border, borderColor, bottomBorder, angle, shadow, again = id(slot)?.let { page.photos.indexOf(it) < slot } == true, without = without, name = "Foto ${slot + 1}")

    fun decal(id: String, key: String, box: RectF, angle: Float = 0f, name: String? = null, photo: Pic? = null, texts: Map<String, String> = emptyMap()): StickerLayer {
        val d = Decals.byId(id); val fields = d.fields.map { Field("$key.${it.key}", it.label, texts[it.key] ?: it.start) }
        val ink = Ink(accent, page.seed + key.hashCode(), photo?.let { shots[it.id] }) { k -> page.texts["$key.$k"] ?: fields.first { it.key == "$key.$k" }.start }
        return StickerLayer(key, name ?: d.name, box, angle, fields, photo.takeIf { d.takesPhoto }) { c, b -> d.draw(this, c, b, ink) }
    }
    /** Adesivo pelo centro e largura, na proporção certa. */
    fun decal(id: String, key: String, cx: Float, cy: Float, w: Float, angle: Float = 0f, name: String? = null, photo: Pic? = null, texts: Map<String, String> = emptyMap()): StickerLayer {
        val hh = w / Decals.byId(id).aspect; return decal(id, key, RectF(cx - w / 2, cy - hh / 2, cx + w / 2, cy + hh / 2), angle, name, photo, texts)
    }
}

class Template(
    val id: String, val name: String, val photos: Int,
    /** Quais dessas fotos precisam de recorte (índices). */
    val cuts: List<Int> = emptyList(),
    /** Quais precisam da versão com a pessoa apagada. */
    val clean: List<Int> = emptyList(),
    /** Só aparece pelo caminho próprio (trocar de lugar, vestir). */
    val special: Boolean = false,
    val build: Kit.() -> List<Layer>,
)

private fun box(l: Float, t: Float, r: Float, b: Float) = RectF(l, t, r, b)
/** Mantém a peça inteira dentro da página. */
private fun RectF.keep(h: Float) = apply { offset(maxOf(0f, -left) - maxOf(0f, right - 1000f), maxOf(0f, -top) - maxOf(0f, bottom - h)) }

object Templates {
    val all = listOf(
        // 1. Papel amassado com foto em cima, detalhe embaixo com o foco da câmera
        Template("papel", "Papel", 2) {
            val m = h * 0.5f; val left = rnd.nextBoolean()
            listOf(
                BackLayer("fundo", box(0f, 0f, 1000f, m), accent) { c, b -> fillPaper(c, b, accent, page.seed) },
                photo("foto1", 0, box(96f, m * 0.17f, 904f, m * 0.935f)), photo("foto2", 1, box(0f, m, 1000f, h)),
                decal("estrelas", "estrelas", if (left) box(14f, 0f, 200f, 200f) else box(800f, 0f, 986f, 200f), vary(6f)),
                decal("foco", "foco", (if (left) 250f else 600f).let { x -> box(x - 100f, m * 1.22f, x + 160f, m * 1.6f) }),
            )
        },
        // 2. Foto inteira, amostra de cor rasgada e os modos do celular atrás da pessoa
        Template("modos", "Modos", 1, cuts = listOf(0)) {
            val right = freeRight(0); val x = if (right) 555f else 60f; val sx = if (right) 90f else 560f; val top = h * (0.075f + rnd.nextFloat() * 0.03f)
            listOf(
                photo("foto1", 0, full()), decal("amostra", "amostra", box(sx, h * 0.38f, sx + 350f, h * 0.38f + 430f), vary(5f)),
                decal("modos", "modos", box(x, top, x + 385f, top + 450f)), CutLayer("recorte1", pic(0), full(), over = "foto1"),
            )
        },
        // 3. Foto inteira, três fotos em preto e branco com moldura e a pessoa saltando por cima
        Template("trio", "Trio", 4, cuts = listOf(0)) {
            val t = h * 0.118f; val b = t + 410f
            listOf(
                photo("foto1", 0, full()), photo("foto2", 1, box(26f, t, 330f, b), gray = true, border = 5f, borderColor = accent),
                photo("foto3", 2, box(348f, t, 652f, b), gray = true, border = 5f, borderColor = accent), photo("foto4", 3, box(670f, t, 974f, b), gray = true, border = 5f, borderColor = accent),
                CutLayer("recorte1", pic(0), full(), over = "foto1"),
            )
        },
        // 4. Quatro fotos em xadrez: duas inteiras, duas com respiro de cor, tampinha no meio
        Template("xadrez", "Xadrez", 4) {
            val m = h / 2; val a = if (rnd.nextBoolean()) 1 else 0
            fun wide(col: Int, row: Int) = box(col * 500f, row * m, col * 500f + 500f, row * m + m)
            fun inset(col: Int, row: Int) = wide(col, row).apply { inset(63f, m * 0.125f) }
            listOf(
                BackLayer("fundo", full(), accent), photo("foto1", 0, wide(a, 0)), photo("foto2", 1, inset(1 - a, 0)), photo("foto3", 2, inset(a, 1)), photo("foto4", 3, wide(1 - a, 1)),
                decal("tampa", "tampa", box(408f, m - 92f, 592f, m + 92f), vary(14f)),
            )
        },
        // 5. Pessoa recortada grande cortada pela borda, com duas fotos organizadas ao lado
        Template("editorial", "Editorial", 3, cuts = listOf(0)) {
            val flip = rnd.nextInt(3) == 0
            fun b(l: Float, t: Float, r: Float, bt: Float) = if (flip) box(1000f - r, t, 1000f - l, bt) else box(l, t, r, bt)
            listOf(
                BackLayer("fundo", full(), accent), photo("foto2", 1, b(258f, h * 0.075f, 850f, h * 0.302f)), photo("foto3", 2, b(363f, h * 0.333f, 955f, h * 0.925f)),
                CutLayer("recorte1", pic(0), b(-190f, -h * 0.06f, 400f, h * 1.02f)),
            )
        },
        // 6. Capa de revista: palavra gigante atrás da pessoa
        Template("capa", "Capa", 1, cuts = listOf(0)) {
            listOf(
                photo("foto1", 0, full()), decal("titulo", "titulo", box(40f, h * 0.05f, 960f, h * 0.05f + 400f)), CutLayer("recorte1", pic(0), full(), over = "foto1"),
                decal("frase", "frase", box(60f, h * 0.86f, 940f, h * 0.86f + 120f), -3f, texts = mapOf("t" to "um dia comum, bem vivido")),
            )
        },
        // 7. Contorno de pincel e coroa de fogo
        Template("contorno", "Contorno", 1, cuts = listOf(0)) {
            val hd = head(0); val w = hd.width() * 1.7f; val r = freeRight(0)
            listOf(
                photo("foto1", 0, full()), decal("fogo", "fogo", hd.centerX(), hd.top - w * 0.26f, w),
                CutLayer("recorte1", pic(0), full(), over = "foto1", fx = Fx.Glow),
                decal("raios", "raios", box(0f, 0f, 120f, 120f).apply { offsetTo(if (r) hd.right + 90f else hd.left - 210f, hd.centerY() - 40f) }.keep(h)),
            )
        },
        // 8. Você e a sua versão desenhada, com vidas de videogame
        Template("gemeo", "Desenho", 1, cuts = listOf(0)) {
            val p = person(0); val right = freeRight(0); val shift = if (right) maxOf(p.width() * 0.82f, 780f - p.centerX()) else minOf(-p.width() * 0.82f, 220f - p.centerX())
            val q = RectF(p).apply { offset(shift, 0f) }; val hd = head(0); val y = (hd.top - 70f).coerceAtLeast(50f); val hx = 2 * q.centerX() - (hd.centerX() + shift)
            listOf(
                photo("foto1", 0, full()), CutLayer("gemeo", pic(0), q, name = "Versão desenho", fx = Fx.Comic, mirror = true, fit = true),
                CutLayer("recorte1", pic(0), full(), over = "foto1"),
                decal("vidas", "vidas1", hd.centerX().coerceIn(130f, 870f), y, 240f, texts = mapOf("n" to "0,5")), decal("vidas", "vidas2", hx.coerceIn(130f, 870f), y, 240f),
            )
        },
        // 9. Escrito de pincel atrás da pessoa
        Template("madrugada", "Pincel", 1, cuts = listOf(0)) {
            val hd = head(0)
            listOf(
                photo("foto1", 0, full()), decal("pincel", "pincel", box(30f, 0f, 970f, 420f).apply { offsetTo(30f, (hd.centerY() - 230f).coerceIn(30f, h * 0.45f)) }),
                CutLayer("recorte1", pic(0), full(), over = "foto1"), decal("bilhete", "bilhete", if (freeRight(0)) 720f else 280f, h * 0.78f, 420f, -8f),
            )
        },
        // 10. Cartões de música voando em volta
        Template("tocando", "Tocando", 4, cuts = listOf(0)) {
            val y = head(0).centerY().coerceIn(h * 0.14f, h * 0.42f)
            listOf(
                photo("foto1", 0, full()),
                decal("musica", "musica1", 250f, y + h * 0.06f, 620f, 24f, "Música 1", pic(1), mapOf("m" to "faixa 1")), decal("musica", "musica2", 770f, y + h * 0.02f, 640f, -32f, "Música 2", pic(2), mapOf("m" to "faixa 2")),
                decal("musica", "musica3", 230f, y + h * 0.34f, 640f, -36f, "Música 3", pic(3), mapOf("m" to "faixa 3")),
                CutLayer("recorte1", pic(0), full(), over = "foto1"),
                decal("musica", "musica4", 540f, h * 0.80f, 300f, -30f, "Música 4", pic(1), mapOf("m" to "faixa 4")), decal("musica", "musica5", 700f, h * 0.91f, 280f, 42f, "Música 5", pic(2), mapOf("m" to "faixa 5")),
            )
        },
        // 11. Mini você dentro de outra foto
        Template("mini", "Mini eu", 2, cuts = listOf(1)) {
            val right = freeRight(0)
            listOf(photo("foto1", 0, full()), CutLayer("mini1", pic(1), (if (right) box(600f, h * 0.42f, 960f, h * 0.965f) else box(40f, h * 0.42f, 400f, h * 0.965f)), name = "Mini eu", fit = true, shadow = true, angle = if (right) -4f else 4f))
        },
        // 12. Tela da câmera com minis andando nas linhas
        Template("camera", "Câmera", 3, cuts = listOf(1, 2)) {
            listOf(
                photo("foto1", 0, full()), decal("camera", "tela", full()),
                CutLayer("mini1", pic(1), box(210f, h * 0.44f, 450f, h * 0.685f), name = "Mini 1", fit = true, shadow = true), CutLayer("mini2", pic(2), box(520f, h * 0.44f, 760f, h * 0.685f), name = "Mini 2", fit = true, shadow = true, mirror = id(1) == id(2)),
            )
        },
        // 13. Vários de você no mesmo lugar, com a música no chão
        Template("clones", "Clones", 4, cuts = listOf(0, 1, 2, 3), clean = listOf(0)) {
            listOf(
                photo("foto1", 0, full(), without = -1), decal("chao", "chao", box(265f, h * 0.65f, 755f, h * 0.65f + 470f).keep(h), photo = pic(0)),
                CutLayer("clone2", pic(2), box(360f, h * 0.27f, 640f, h * 0.72f), name = "Clone do meio", fit = true, shadow = true),
                CutLayer("clone1", pic(1), box(-20f, h * 0.22f, 360f, h * 0.985f), name = "Clone da esquerda", fit = true, shadow = true), CutLayer("clone3", pic(3), box(640f, h * 0.22f, 1020f, h * 0.985f), name = "Clone da direita", fit = true, shadow = true, mirror = true),
            )
        },
        // 14. Pessoa rasgada em tiras, com o fundo aparecendo no meio
        Template("rasgado", "Rasgado", 1, cuts = listOf(0), clean = listOf(0)) {
            listOf(photo("foto1", 0, full(), without = -1), CutLayer("recorte1", pic(0), full(), over = "foto1", fx = Fx.Slices, grab = true))
        },
        // 15. Fantasma: a segunda foto, transparente, por cima da primeira
        Template("alma", "Fantasma", 2, cuts = listOf(1)) {
            listOf(photo("foto1", 0, full()), CutLayer("alma", pic(1), full(), over = "foto1", name = "Fantasma", fx = Fx.Ghost, grab = true))
        },
        // 16. Celulares com zoom em partes da foto
        Template("celulares", "Celulares", 1) {
            val p = person(0); val hd = head(0)
            fun phone(k: String, cx: Float, cy: Float, n: String) = PhotoLayer(k, pic(0), box(cx - 205f, cy - 98f, cx + 205f, cy + 98f).keep(h), phone = true, shadow = true, window = k, lens = 1.35f, name = n)
            listOf(photo("foto1", 0, full()), phone("cel1", hd.centerX() + 40f, hd.centerY(), "Celular de cima"), phone("cel2", p.centerX() - 90f, p.top + p.height() * 0.48f, "Celular do meio"), phone("cel3", p.centerX() + 60f, minOf(p.bottom - 110f, h - 120f), "Celular de baixo"))
        },
        // 17. O chão vira mapa
        Template("mapa", "Mapa", 2, cuts = listOf(0)) {
            listOf(photo("foto1", 0, full()), decal("mapa", "mapa", 500f, h * 0.36f, 830f, 14f, photo = pic(1)), CutLayer("recorte1", pic(0), full(), over = "foto1"))
        },
        // 18. Passeio de rua 360
        Template("rua", "Rua 360", 1) { listOf(photo("foto1", 0, full()), decal("rua", "rua", full())) },
        // 19 e 20. Um pedaço da foto fugiu para cima
        Template("quebra", "Quebra-cabeça", 1) { pieceOut(this, "fPuzzle", Shape.Puzzle, 480f, false) },
        Template("estrela", "Estrela", 1) { pieceOut(this, "fStar", Shape.Star, 380f, true) },
        // 21. Quadrado de céu no rosto
        Template("quadrado", "Quadrado", 1) {
            val hd = head(0); val s = maxOf(hd.width() * 1.05f, 170f)
            val sky = if (freeRight(0)) 0.86f else 0.14f
            listOf(photo("foto1", 0, full()), PhotoLayer("quadro", pic(0), box(hd.centerX() - s / 2, hd.centerY() - s * 0.35f, hd.centerX() + s / 2, hd.centerY() + s * 0.65f).keep(h), start = Adjust(3f, sky, 0.1f), name = "Quadrado"))
        },
        // 22. Diabinhos posando junto
        Template("diabinhos", "Diabinhos", 1, cuts = listOf(0)) {
            val p = person(0); val hd = head(0); val top = (hd.top - 40f).coerceIn(20f, h * 0.45f); val mh = h - top; val mw = mh * 0.5f
            val sh = maxOf(hd.bottom + hd.height() * 0.45f, top + mh * 0.41f); val aw = hd.width() * 1.6f
            listOf(
                photo("foto1", 0, full()), decal("diabinho", "diabo1", box(p.left - mw * 0.8f, top, p.left + mw * 0.2f, h)), decal("diabinho2", "diabo2", box(p.right - mw * 0.2f, top, p.right + mw * 0.8f, h)),
                CutLayer("recorte1", pic(0), full(), over = "foto1"),
                decal("braco", "braco1", box(hd.centerX() - aw * 1.25f, sh - aw * 0.3f, hd.centerX() - aw * 0.25f, sh + aw * 0.65f)), decal("braco2", "braco2", box(hd.centerX() + aw * 0.25f, sh - aw * 0.3f, hd.centerX() + aw * 1.25f, sh + aw * 0.65f)),
            )
        },
        // 23. Look montado sobre fundo claro
        Template("cabide", "Look", 4, cuts = listOf(0, 1, 2, 3)) {
            listOf(
                BackLayer("fundo", full(), 0xFFE4E5DF.toInt()),
                CutLayer("peca1", pic(0), box(170f, h * 0.05f, 860f, h * 0.44f), name = "Peça 1", fit = true), CutLayer("peca2", pic(1), box(450f, h * 0.43f, 950f, h * 0.94f), name = "Peça 2", fit = true),
                CutLayer("peca3", pic(2), box(90f, h * 0.66f, 480f, h * 0.88f), name = "Peça 3", fit = true), CutLayer("peca4", pic(3), box(100f, h * 0.48f, 270f, h * 0.6f), name = "Peça 4", fit = true),
            )
        },
        // 24. Dupla recortada em fundo branco
        Template("dupla", "Dupla", 2, cuts = listOf(0, 1)) {
            listOf(
                BackLayer("fundo", full(), -1), decal("legenda", "legenda", 500f, h * 0.2f, 460f),
                CutLayer("dupla1", pic(0), box(100f, h * 0.29f, 580f, h * 0.76f), name = "Pessoa grande", fit = true), CutLayer("dupla2", pic(1), box(610f, h * 0.5f, 860f, h * 0.76f), name = "Pessoa pequena", fit = true),
            )
        },
        // 25. Três fotos deitadas, para virar o celular
        Template("deitadas", "Deitadas", 3) {
            (0..2).map { i -> val cy = h * (i + 0.5f) / 3; photo("foto${i + 1}", i, box(500f - h / 6, cy - 500f, 500f + h / 6, cy + 500f), angle = 90f) }
        },
        // 26. Fotos reveladas jogadas em cima do papel
        Template("reveladas", "Reveladas", 3) {
            val w = 500f; val hh = 600f; val y = (h - 1333f) / 2
            fun f(i: Int, x: Float, t: Float, a: Float) = photo("foto$i", i - 1, box(x, y + t, x + w, y + t + hh), border = 24f, bottomBorder = 92f, borderColor = Colors.PAPER, angle = a, shadow = true)
            listOf(
                BackLayer("fundo", full(), accent) { c, b -> fillPaper(c, b, accent, page.seed) }, f(1, 60f, 70f, -6f + vary(3f)), f(2, 440f, 330f, 5f + vary(3f)), f(3, 110f, 680f, -2f + vary(4f)),
                decal("estrelas", "estrelas", box(700f, y + 90f, 900f, y + 290f), vary(20f)), decal("frase", "frase", box(600f, y + 1050f, 980f, y + 1200f), -8f),
            )
        },
        // 27. Uma foto grande com três detalhes em tira
        Template("tira", "Tira", 4) {
            val flip = rnd.nextBoolean(); val g = 28f; val x = if (flip) 1000f - 660f - g else g; val sx = if (flip) g else 660f + 2 * g; val sw = 1000f - 660f - 3 * g; val sh = (h - 4 * g) / 3
            listOf(
                BackLayer("fundo", full(), accent), photo("foto1", 0, box(x, g, x + 660f, h - g)), photo("foto2", 1, box(sx, g, sx + sw, g + sh)),
                photo("foto3", 2, box(sx, 2 * g + sh, sx + sw, 2 * g + 2 * sh), gray = true), photo("foto4", 3, box(sx, 3 * g + 2 * sh, sx + sw, 3 * g + 3 * sh)), decal("foco", "foco", box(x + 200f, h * 0.3f, x + 460f, h * 0.3f + 250f)),
            )
        },
        // Pela tela de referências: você no lugar da pessoa da foto 1
        Template("troca", "Trocar de lugar", 2, cuts = listOf(0, 1), special = true) {
            val t = if (shot(0)?.people.isNullOrEmpty()) -1 else page.target
            listOf(PhotoLayer("foto1", pic(0), full(), without = t, name = "Referência"), CutLayer("eu", pic(1), box(250f, h * 0.2f, 750f, h), name = "Eu", replace = true, grab = true))
        },
        // Pela tela de referências: as roupas entram por cima da foto 1
        Template("vestir", "Vestir", 1, cuts = listOf(0), special = true) {
            listOf(photo("foto1", 0, full())) + (1 until page.photos.size).map { CutLayer("roupa${id(it)}", pic(it), full(), over = "foto1", name = shot(it)?.garment?.let { g -> if (g.worn != null) "Look inteiro" else g.kind.label } ?: "Roupa", grab = true) }
        },
    )

    private fun pieceOut(k: Kit, decal: String, shape: Shape, size: Float, plaid: Boolean): List<Layer> = with(k) {
        val m = h / 2; val s = shot(0)
        var cx = if (s == null || rnd.nextBoolean()) 330f else 650f; var cy = m * 1.5f + vary(m * 0.12f); var start: Adjust? = null
        val f = s?.faces?.maxByOrNull { it.width() }
        if (shape == Shape.Star && f != null) {
            // como na referência: rosto bem de perto e a estrela em cima de um olho
            val bw = s.bitmap.width.toFloat(); val bh = s.bitmap.height.toFloat(); val fit = maxOf(1000f / bw, m / bh)
            val z = (900f / (f.width() * bw) / fit).coerceIn(1f, 3f); val k = fit * z; val w = 1000f / k; val t = m / k
            val eyeX = (f.centerX() + f.width() * (if (rnd.nextBoolean()) 0.21f else -0.21f)) * bw; val eyeY = (f.top + f.height() * 0.44f) * bh
            val x = (f.centerX() * bw - w / 2).coerceIn(0f, bw - w); val y = (eyeY - t / 2).coerceIn(0f, bh - t)
            start = Adjust(zoom = z, fx = f.centerX(), fy = eyeY / bh); cx = (eyeX - x) * k; cy = m + (eyeY - y) * k
        }
        val base = photo("foto1", 0, box(0f, m, 1000f, h)).let { if (start == null) it else PhotoLayer("foto1", pic(0), box(0f, m, 1000f, h), start = start, name = "Foto 1") }
        listOf(
            BackLayer("fundo", box(0f, 0f, 1000f, m), accent) { c, b -> if (plaid) plaid(c, b, accent) else c.drawRect(b, android.graphics.Paint().apply { color = accent }) }, base,
            decal(decal, "furo", cx, cy, size, name = "Buraco"),
            PhotoLayer("peca", pic(0), box(500f - size / 2, m / 2 - size / 2, 500f + size / 2, m / 2 + size / 2), shape = shape, window = "furo", name = "Pedaço da foto"),
        )
    }

    val shown = all.filter { !it.special }
    fun byId(id: String) = all.first { it.id == id }
}
