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

/** As referências salvas: cópias guardadas dentro do app, para não sumirem se a foto original for apagada. */
object Refs {
    var items by mutableStateOf<List<File>>(emptyList()); private set
    /** Referência que está aparecendo apagada na câmera, para copiar a pose. */
    var ghost by mutableStateOf<File?>(null)
    /** Foto tirada com a referência na tela, pronta para entrar no lugar da pessoa. */
    var taken by mutableStateOf<Pair<File, Uri>?>(null)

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
