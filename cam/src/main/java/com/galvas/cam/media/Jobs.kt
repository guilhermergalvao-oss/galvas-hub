package com.galvas.cam.media

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Fila de trabalho: a câmera fica livre enquanto as fotos e vídeos são melhorados um de cada vez. */
object Jobs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val one = Mutex() // um por vez: duas fotos grandes juntas podem estourar a memória

    var photos by mutableIntStateOf(0); private set
    var video by mutableStateOf(false); private set
    var videoProgress by mutableFloatStateOf(0f); private set

    /** Foto recém-tirada, ainda no arquivo temporário. */
    fun photo(ctx: Context, tmp: File, turbo: Boolean, saved: (Uri) -> Unit = {}) {
        val app = ctx.applicationContext
        photos++
        scope.launch {
            try {
                val out = one.withLock {
                    withContext(Dispatchers.IO) {
                        val stamp = Library.stamp()
                        val improved = if (!turbo) null else try {
                            // teto de 4080 px (12 MP), que é o tamanho real das fotos do A05
                            Photos.load(tmp, 4080)?.let { src -> Photos.enhance(src, 1f).also { src.recycle() } }
                        } catch (e: OutOfMemoryError) { null }
                        if (improved != null) {
                            val name = "IMG_TURBO_$stamp"
                            val uri = Library.saveBitmap(app, improved, name)
                            improved.recycle()
                            if (uri != null) runCatching { Library.keepOriginal(app, tmp, name) }
                            uri ?: Library.saveFile(app, tmp, "IMG_$stamp", false)
                        } else Library.saveFile(app, tmp, "IMG_$stamp", false)
                    }
                }
                if (out == null) toast(app, "Não consegui salvar a foto. Veja se o celular tem espaço livre.") else saved(out)
                Library.refresh(app)
            } finally { tmp.delete(); photos-- }
        }
    }

    fun video(ctx: Context, uri: Uri) {
        val app = ctx.applicationContext
        scope.launch {
            one.withLock {
                video = true; videoProgress = 0f
                val out = try { VideoTurbo.run(app, uri) { videoProgress = it } } catch (e: Exception) { null } finally { video = false }
                toast(app, if (out != null) "Vídeo melhorado! O original também ficou na galeria." else "Não deu para melhorar este vídeo. O original está salvo.")
                Library.refresh(app)
            }
        }
    }

    private fun toast(ctx: Context, s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
}
