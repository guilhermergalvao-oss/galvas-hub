package com.galvas.cam.refs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.galvas.cam.media.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Refazer comigo": junta as fotos da pessoa, a referência e um pedido pronto e abre no app de IA que ela escolher.
 * O pedido é por uma foto NOVA de quem está usando o app; a referência só ensina a pose, a luz e o enquadramento.
 */
object Remake {
    const val MAX = 3

    fun text(mine: Int) = (if (mine == 1) "A primeira imagem é uma foto minha. " else "As $mine primeiras imagens são fotos minhas. ") +
        "A última imagem é só uma referência de estilo.\n\n" +
        "Crie uma foto nova e realista minha, como se eu mesmo tivesse tirado uma foto daquele jeito.\n" +
        "- Mantenha exatamente o meu rosto, meus traços, tom de pele, cabelo, idade e tipo de corpo. Não me embeleze.\n" +
        "- Use as roupas que estou vestindo nas minhas fotos.\n" +
        "- Copie da referência: a pose, o enquadramento, o ângulo, a luz, as cores e os efeitos ou desenhos.\n" +
        "- Faça um cenário parecido, não o mesmo lugar.\n" +
        "- Não use o rosto nem o corpo da pessoa da referência, e não coloque outras pessoas reais.\n" +
        "- Formato em pé, 3:4, sem texto nem marca extra."

    /** Cópias menores das fotos, minhas primeiro e a referência por último. null se alguma não abriu. */
    suspend fun files(ctx: Context, ref: File, mine: List<Uri>): List<File>? = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "enviar").apply { deleteRecursively(); mkdirs() }
        val all = mine.take(MAX).map { Photos.load(ctx, it, 1600) } + Photos.load(ref, 1600)
        all.mapIndexed { i, b ->
            val f = File(dir, if (i == all.lastIndex) "referencia.jpg" else "eu_${i + 1}.jpg")
            if (b == null || runCatching { f.outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 92, it)) } }.isFailure) return@withContext null
            f
        }
    }

    fun intent(ctx: Context, files: List<File>): Intent {
        val uris = ArrayList(files.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.enviar", it) }); val t = text(files.size - 1)
        return Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).putExtra(Intent.EXTRA_TEXT, t)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("fotos", uris[0]).also { c -> uris.drop(1).forEach { c.addItem(ClipData.Item(it)) } } }
    }

    /** Nem todo app recebe o texto junto com as fotos: ele também fica copiado, é só colar. */
    fun open(ctx: Context, files: List<File>) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Pedido", text(files.size - 1)))
        ctx.startActivity(Intent.createChooser(intent(ctx, files), "Abrir na IA"))
    }
}
