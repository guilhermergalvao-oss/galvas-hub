package com.galvas.cam.refs

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.galvas.cam.media.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Referência que já é uma montagem: [template] é o modelo igual a ela. [scene]: também dá para entrar na cena, porque é uma foto com uma pessoa. */
class Recipe(val template: String, val accent: Int? = null, val scene: Boolean = false)

/** As referências salvas: cópias guardadas dentro do app, para não sumirem se a foto original for apagada. */
object Refs {
    var items by mutableStateOf<List<File>>(emptyList()); private set
    /** Referência que está aparecendo apagada na câmera, para copiar a pose. */
    var ghost by mutableStateOf<File?>(null)
    /** Foto tirada com a referência na tela, pronta para entrar no lugar da pessoa. */
    var taken by mutableStateOf<Pair<File, Uri>?>(null)

    private val red = 0xFFBF1116.toInt(); private val pink = 0xFFFADAF4.toInt()
    // as que vêm no app (cam/referencias/inicial), pelo número
    private val recipes = mapOf(
        1 to Recipe("diabinhos", scene = true), 2 to Recipe("gemeo"), 3 to Recipe("madrugada", scene = true), 4 to Recipe("quadrado"), 6 to Recipe("contorno", scene = true), 7 to Recipe("cabide"), 8 to Recipe("deitadas"),
        9 to Recipe("alma"), 10 to Recipe("dupla"), 11 to Recipe("dupla"), 12 to Recipe("tocando"), 13 to Recipe("mini"), 14 to Recipe("mapa"), 15 to Recipe("rua", scene = true), 16 to Recipe("celulares"),
        17 to Recipe("mini"), 18 to Recipe("mini"), 19 to Recipe("camera"), 20 to Recipe("rasgado"), 21 to Recipe("clones"), 22 to Recipe("camera"), 23 to Recipe("estrela", 0xFF1B2238.toInt()),
        24 to Recipe("quebra", pink), 25 to Recipe("quebra", pink), 26 to Recipe("quebra", pink), 27 to Recipe("editorial", red), 28 to Recipe("trio", red, scene = true), 29 to Recipe("xadrez", red), 30 to Recipe("modos", red, scene = true), 31 to Recipe("papel", red),
    )
    fun recipe(f: File) = Regex("a_ref(\\d+)\\.jpg").matchEntire(f.name)?.let { recipes[it.groupValues[1].toInt()] }

    private fun dir(ctx: Context) = File(ctx.filesDir, "referencias").apply { mkdirs() }

    suspend fun load(ctx: Context) = withContext(Dispatchers.IO) {
        // na primeira vez, copia as que vieram junto com o app
        val mark = File(ctx.filesDir, "referencias_iniciais")
        if (!mark.exists()) {
            val names = runCatching { ctx.assets.list("inicial")?.sortedDescending() }.getOrNull().orEmpty()
            val ok = names.all { n -> runCatching { ctx.assets.open("inicial/$n").use { i -> File(dir(ctx), "a_$n").outputStream().use { i.copyTo(it) } } }.isSuccess }
            if (ok) mark.createNewFile()
        }
        read(ctx)
    }.let { items = it }

    // as suas (r_...) primeiro, da mais nova para a mais antiga
    private fun read(ctx: Context) = dir(ctx).listFiles()?.filter { it.extension == "jpg" }?.sortedByDescending { it.name }.orEmpty()

    /** Devolve quantas entraram. */
    suspend fun add(ctx: Context, uris: List<Uri>): Int {
        val n = withContext(Dispatchers.IO) {
            uris.reversed().mapIndexed { i, u ->
                runCatching {
                    val b = Photos.load(ctx, u, 1600)!!; val f = File(dir(ctx), "r_%d_%03d.jpg".format(System.currentTimeMillis(), i))
                    try { f.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 90, it)) } } catch (e: Exception) { f.delete(); throw e } finally { b.recycle() }
                }.isSuccess
            }.count { it }
        }
        items = withContext(Dispatchers.IO) { read(ctx) }
        return n
    }

    suspend fun delete(ctx: Context, f: File) {
        if (ghost == f) ghost = null
        withContext(Dispatchers.IO) { f.delete() }; items = withContext(Dispatchers.IO) { read(ctx) }
    }
}
