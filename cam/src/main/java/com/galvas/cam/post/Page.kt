package com.galvas.cam.post

import android.graphics.Bitmap
import android.graphics.RectF
import com.galvas.cam.core.Body

/** Uma foto dentro do criador de posts, já analisada. tall: quanto o assunto é mais alto que largo (pessoa em pé > 1). */
class Shot(
    val id: Long, val bitmap: Bitmap, val tiny: IntArray, val fx: Float, val fy: Float, val strong: Float, val tall: Float = 1f,
    /** Rostos encontrados, em 0..1 da foto. */
    val faces: List<RectF> = emptyList(),
    /** Peças feitas pelo app (roupa vestida, fundo limpo) não entram no sorteio de fotos. */
    val made: Boolean = false,
) {
    val aspect = bitmap.width.toFloat() / bitmap.height
    /** Todo mundo junto, sem fundo. null enquanto não fica pronto ou se não achou nada. */
    @Volatile var cut: Piece? = null
    /** Uma peça por pessoa, da esquerda para a direita, quando há mais de uma. */
    @Volatile var people: List<Piece> = emptyList()
    var cutTried = false
    /** A foto sem alguém: -1 = sem ninguém, n = sem a pessoa n, 100+n = só com a pessoa n. */
    val clean = java.util.concurrent.ConcurrentHashMap<Int, Bitmap>()
    /** Pose de cada pessoa (-1 = o recorte todo). */
    val bodies = java.util.concurrent.ConcurrentHashMap<Int, Body>()
    /** Roupa: a peça original, para poder vestir de outro jeito. */
    var garment: Garment? = null

    fun piece(who: Int) = people.getOrNull(who) ?: cut
}

/** Ajuste feito com os dedos. zoom/fx/fy: o que aparece dentro da foto. dx/dy/size/turn: lugar, tamanho e giro da peça na página. */
data class Adjust(val zoom: Float = 1f, val fx: Float? = null, val fy: Float? = null, val dx: Float = 0f, val dy: Float = 0f, val size: Float = 1f, val turn: Float = 0f)

enum class Format(val label: String, val w: Int, val h: Int) {
    Feed("3:4", 1440, 1920), Classic("4:5", 1440, 1800), Story("9:16", 1080, 1920);
    /** Altura quando a largura vale 1000. */
    val units get() = 1000f * h / w
}

/** Jeito de mostrar um recorte. */
enum class Fx(val label: String) { Plain("Normal"), Glow("Contorno"), Comic("Desenho"), Slices("Rasgado"), Ghost("Fantasma") }

/** Peça que a pessoa colocou por conta própria, em qualquer modelo. */
data class Extra(val key: String, val kind: Kind, val photo: Long = 0, val sticker: String = "") { enum class Kind { Photo, Cut, Sticker } }

/** Uma página do post. É imutável: cada mudança cria outra, e por isso o "desfazer" é simples. */
data class Page(
    val id: Long,
    val template: String,
    val photos: List<Long>,
    val accent: Int,
    val seed: Long,
    val adjust: Map<String, Adjust> = emptyMap(),
    val hidden: Set<String> = emptySet(),
    val gray: Map<String, Boolean> = emptyMap(),
    val texts: Map<String, String> = emptyMap(),
    val extras: List<Extra> = emptyList(),
    /** Ordem das camadas, de trás para a frente. Vazio = a do modelo. */
    val order: List<String> = emptyList(),
    val fx: Map<String, Fx> = emptyMap(),
    /** Foto -> qual pessoa dela aparece; sem valor = todas juntas. */
    val who: Map<Long, Int> = emptyMap(),
    /** Em "trocar de lugar": qual pessoa da referência sai. */
    val target: Int = 0,
) {
    fun adjustOf(key: String) = adjust[key] ?: Adjust()
}
