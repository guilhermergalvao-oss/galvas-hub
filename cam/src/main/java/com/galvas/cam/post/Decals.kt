package com.galvas.cam.post

import android.graphics.Canvas
import android.graphics.RectF
import com.galvas.cam.core.Colors

/** O que um adesivo recebe na hora de se desenhar. */
class Ink(val accent: Int, val seed: Long, val photo: Shot?, val text: (String) -> String)

/** Um texto que dá para mudar: chave, nome para mostrar e valor inicial. */
class Field(val key: String, val label: String, val start: String)

/** Um tipo de adesivo. Todos aparecem em "Adicionar" e podem ser usados pelos modelos. */
class Decal(
    val id: String, val name: String, /** largura / altura */ val aspect: Float, val width: Float = 420f,
    val fields: List<Field> = emptyList(), val takesPhoto: Boolean = false, val draw: Stickers.(Canvas, RectF, Ink) -> Unit,
)

object Decals {
    private val RED = 0xFFE3141C.toInt(); private val YELLOW = 0xFFFFD21F.toInt()
    val all: List<Decal> = listOf(
        Decal("pincel", "Texto de pincel", 2.6f, 620f, listOf(Field("t", "Texto", "3:30"))) { c, b, i -> brush(c, b, i.text("t"), Colors.PAPER) },
        Decal("bilhete", "Texto à mão", 3.4f, 480f, listOf(Field("t", "Texto", "por quê?!"))) { c, b, i -> note(c, b, i.text("t"), Colors.PAPER) },
        Decal("frase", "Frase cursiva", 5f, 700f, listOf(Field("t", "Frase", "guarda essa"))) { c, b, i -> script(c, b, i.text("t"), Colors.PAPER) },
        Decal("titulo", "Título grande", 2.3f, 900f, listOf(Field("t", "Título", "HOJE"))) { c, b, i -> title(c, b, i.text("t"), i.accent) },
        Decal("musica", "Tocador de música", 2.5f, 560f, listOf(Field("m", "Música", "minha música"), Field("a", "Artista", "Ouvindo agora")), true) { c, b, i -> player(c, b, i.text("m"), i.text("a"), i.photo, i.accent) },
        Decal("chao", "Música no chão", 0.95f, 560f, listOf(Field("m", "Música", "minha música"), Field("a", "Artista", "Ouvindo agora")), true) { c, b, i -> floor(c, b, i.text("m"), i.text("a"), i.photo, i.accent) },
        Decal("mapa", "Mapa", 1.9f, 760f, listOf(Field("b", "Bairro", "meu bairro"), Field("r", "Rua", "estou aqui")), true) { c, b, i -> map(c, b, i.text("b"), i.text("r"), i.photo, i.accent, i.seed) },
        Decal("alfinete", "Alfinete", 0.68f, 110f) { c, b, _ -> pin(c, b) },
        Decal("estrelas", "Estrelas", 1f, 200f) { c, b, i -> stars(c, b, i.seed) },
        Decal("fogo", "Fogo", 1.35f, 380f) { c, b, _ -> fire(c, b, YELLOW, RED) },
        Decal("raios", "Raiozinhos", 1f, 130f) { c, b, _ -> sparks(c, b, RED, YELLOW) },
        Decal("vidas", "Vidas", 23f / 7f, 260f, listOf(Field("n", "Quantas vidas (0 a 3)", "2,5"))) { c, b, i -> hearts(c, b, i.text("n").replace(',', '.').toFloatOrNull()?.coerceIn(0f, 3f) ?: 2.5f, RED) },
        Decal("diabinho", "Diabinho", 0.5f, 430f) { c, b, i -> monster(c, b, if (Colors.luma(i.accent) < 0.12f) RED else i.accent, false) },
        Decal("diabinho2", "Diabinho virado", 0.5f, 430f) { c, b, i -> monster(c, b, if (Colors.luma(i.accent) < 0.12f) RED else i.accent, true) },
        Decal("braco", "Braço do diabinho", 1.05f, 260f) { c, b, i -> arm(c, b, if (Colors.luma(i.accent) < 0.12f) RED else i.accent, false) },
        Decal("braco2", "Braço virado", 1.05f, 260f) { c, b, i -> arm(c, b, if (Colors.luma(i.accent) < 0.12f) RED else i.accent, true) },
        Decal("planeta", "Planeta", 1f, 240f) { c, b, _ -> planet(c, b, -1) },
        Decal("foco", "Foco", 1.04f, 260f) { c, b, _ -> focus(c, b) },
        Decal("tampa", "Tampinha", 1f, 190f, listOf(Field("t", "Tampinha", "bom dia"))) { c, b, i -> cap(c, b, i.accent, i.text("t")) },
        Decal("amostra", "Amostra de cor", 0.814f, 350f, listOf(Field("cor", "Nome da cor", "cor do dia"))) { c, b, i -> swatch(c, b, i.accent, i.text("cor"), i.seed) },
        Decal("modos", "Modos do celular", 0.856f, 385f, listOf(Field("m1", "Modo 1", "Não perturbe"), Field("m2", "Modo 2", "Pessoal"), Field("m3", "Modo 3", "Dormir"), Field("m4", "Modo ligado", "só eu"))) { c, b, i -> pills(c, b, listOf("m1", "m2", "m3", "m4").map(i.text)) },
        Decal("camera", "Tela da câmera", 0.75f, 1000f) { c, b, _ -> camera(c, b) },
        Decal("rua", "Tela de rua 360", 0.75f, 1000f, listOf(Field("t", "Nome", "minha rua"))) { c, b, i -> street(c, b, i.text("t"), true) },
        Decal("legenda", "Texto simples", 8f, 600f, listOf(Field("t", "Texto", "ideia de pose:"))) { c, b, i -> plain(c, b, i.text("t"), Colors.INK) },
        Decal("fPuzzle", "Peça de quebra-cabeça", 1f, 420f) { c, b, i -> hole(c, b, Shape.Puzzle, i.accent) },
        Decal("fStar", "Estrela lisa", 1f, 360f) { c, b, i -> hole(c, b, Shape.Star, i.accent) },
    )
    private val map = all.associateBy { it.id }
    fun byId(id: String): Decal = map.getValue(id)
}
