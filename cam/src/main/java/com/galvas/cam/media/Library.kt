package com.galvas.cam.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Media(val uri: Uri, val name: String, val video: Boolean, val date: Long, val durationMs: Long) {
    val isPost get() = name.startsWith("POST_")
    val isTurbo get() = name.contains("TURBO")
}

/** A galeria do app: a pasta GalvasCam do celular (as fotos também aparecem na galeria normal). */
object Library {
    private const val ALBUM = "GalvasCam"
    val imagePath = "${Environment.DIRECTORY_PICTURES}/$ALBUM"
    val videoPath = "${Environment.DIRECTORY_MOVIES}/$ALBUM"

    var items by mutableStateOf<List<Media>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set

    fun stamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    suspend fun refresh(ctx: Context) {
        val list = withContext(Dispatchers.IO) {
            query(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false) + query(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
        }
        items = list.sortedByDescending { it.date }
        loaded = true
    }

    private fun query(ctx: Context, base: Uri, video: Boolean): List<Media> = runCatching {
        val cols = mutableListOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED)
        if (video) cols += MediaStore.Video.Media.DURATION
        val out = ArrayList<Media>()
        ctx.contentResolver.query(
            base, cols.toTypedArray(), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("%/$ALBUM/%"), null,
        )?.use { c ->
            while (c.moveToNext()) out += Media(
                ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1) ?: "", video,
                c.getLong(2), if (video) c.getLong(3) else 0,
            )
        }
        out
    }.getOrDefault(emptyList())

    /** Grava um arquivo novo na pasta do app. Se der erro no meio, não deixa arquivo pela metade. */
    private fun insert(ctx: Context, name: String, video: Boolean, write: (java.io.OutputStream) -> Unit): Uri? {
        val cr = ctx.contentResolver
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = cr.insert(base, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (video) videoPath else imagePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }) ?: return null
        return try {
            (cr.openOutputStream(uri) ?: error("sem saída")).use(write)
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            runCatching { cr.delete(uri, null, null) }
            null
        }
    }

    fun saveBitmap(ctx: Context, bmp: Bitmap, name: String): Uri? =
        insert(ctx, "$name.jpg", false) { if (!bmp.compress(Bitmap.CompressFormat.JPEG, 95, it)) error("jpeg") }

    fun saveFile(ctx: Context, f: File, name: String, video: Boolean): Uri? =
        insert(ctx, name + if (video) ".mp4" else ".jpg", video) { o -> f.inputStream().use { it.copyTo(o) } }

    // Originais das fotos com Turbo, só para o botão "ver antes". Guarda as 60 últimas.
    private fun dir(ctx: Context) = File(ctx.filesDir, "originais").apply { mkdirs() }
    fun original(ctx: Context, m: Media): File? = File(dir(ctx), m.name).takeIf { it.exists() }
    fun keepOriginal(ctx: Context, src: File, name: String) {
        src.copyTo(File(dir(ctx), "$name.jpg"), overwrite = true)
        dir(ctx).listFiles()?.sortedByDescending { it.lastModified() }?.drop(60)?.forEach { it.delete() }
    }
}
