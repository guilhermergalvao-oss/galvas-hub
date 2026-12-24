package com.galvas.cam.post

import android.graphics.Bitmap
import android.graphics.Rect

/** Uma foto dentro do criador de posts, já analisada. tall: quanto o assunto é mais alto que largo (pessoa em pé > 1). */
class Shot(val id: Long, val bitmap: Bitmap, val tiny: IntArray, val fx: Float, val fy: Float, val strong: Float, val tall: Float = 1f) {
    val aspect = bitmap.width.toFloat() / bitmap.height
    /** Pessoa/objeto sem fundo, do mesmo tamanho da foto. null enquanto não fica pronto ou se não achou nada. */
    var cut: Bitmap? = null
    var cutBox: Rect? = null
    var cutTried = false
}

/** Ajuste feito com os dedos: em foto, fx/fy é o ponto central e zoom aproxima; em adesivo, dx/dy move e zoom aumenta. */
data class Adjust(val zoom: Float = 1f, val fx: Float? = null, val fy: Float? = null, val dx: Float = 0f, val dy: Float = 0f)

enum class Format(val label: String, val w: Int, val h: Int) {
    Feed("3:4", 1440, 1920), Classic("4:5", 1440, 1800), Story("9:16", 1080, 1920);
    /** Altura quando a largura vale 1000. */
    val units get() = 1000f * h / w
}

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
)
