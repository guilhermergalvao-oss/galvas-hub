package com.galvas.hub.system

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.galvas.hub.data.Store
import com.galvas.hub.ui.theme.Hub
import java.io.ByteArrayOutputStream
import java.io.File

/** Prints e análise de tela. Usa a gravação de tela oficial do Android: ele sempre pergunta antes. */
object ScreenTools {
    private const val SHOT_FILE = "ultimo_print.jpg"

    /** Pede para capturar a tela e salva na galeria, em Imagens/Galvas Hub. */
    fun print(ctx: Context) = ask(ctx, false, null)

    /** Captura a tela e pede para a IA explicar. [question] vazio = análise geral. */
    fun analyze(ctx: Context, question: String?) = ask(ctx, true, question)

    private fun ask(ctx: Context, analyze: Boolean, question: String?) = ctx.startActivity(
        android.content.Intent(ctx, com.galvas.hub.ShotActivity::class.java)
            .putExtra("analyze", analyze).putExtra("question", question)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )

    fun save(ctx: Context, bmp: Bitmap): Uri? = try {
        val name = "Print_GalvasHub_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Galvas Hub")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        uri?.let { u -> ctx.contentResolver.openOutputStream(u)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        uri
    } catch (e: Exception) {
        null
    }

    /** Guarda o último print (para perguntar mais sobre ele no assistente). */
    fun keepLast(ctx: Context, bmp: Bitmap) {
        runCatching {
            File(ctx.cacheDir, SHOT_FILE).outputStream().use { scaled(bmp).compress(Bitmap.CompressFormat.JPEG, 82, it) }
            val s = Store(ctx)
            s.putLong("shotAt", System.currentTimeMillis())
            s.putBool("shotAttach", true)
        }
    }

    /** Há um print recente (10 min) anexado às perguntas do assistente? */
    fun attached(ctx: Context): Boolean {
        val s = Store(ctx)
        return s.getBool("shotAttach", false) &&
            System.currentTimeMillis() - s.getLong("shotAt", 0) < 10 * 60_000 &&
            File(ctx.cacheDir, SHOT_FILE).exists()
    }

    fun detach(ctx: Context) = Store(ctx).putBool("shotAttach", false)

    fun lastThumb(ctx: Context): ImageBitmap? =
        runCatching { BitmapFactory.decodeFile(File(ctx.cacheDir, SHOT_FILE).path)?.asImageBitmap() }.getOrNull()

    fun lastBase64(ctx: Context): String? = runCatching {
        Base64.encodeToString(File(ctx.cacheDir, SHOT_FILE).readBytes(), Base64.NO_WRAP)
    }.getOrNull()

    fun toBase64(bmp: Bitmap): String {
        val out = ByteArrayOutputStream()
        scaled(bmp).compress(Bitmap.CompressFormat.JPEG, 82, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Reduz para no máximo 1600 px no lado maior (texto continua legível e o envio fica leve). */
    private fun scaled(bmp: Bitmap): Bitmap {
        val maxSide = maxOf(bmp.width, bmp.height)
        if (maxSide <= 1600) return bmp
        val f = 1600f / maxSide
        return Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt(), (bmp.height * f).toInt(), true)
    }
}

// ===================== Card de resposta por cima da tela =====================

class AnswerOverlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var root: ComposeView? = null
    private var owner: OverlayOwner? = null

    private val text = mutableStateOf("")
    private val loading = mutableStateOf(false)
    private val thumb = mutableStateOf<ImageBitmap?>(null)
    var onAskMore: () -> Unit = {}
    var onSave: () -> Unit = {}
    var onClosed: () -> Unit = {}

    fun showLoading(shot: Bitmap?) {
        thumb.value = shot?.let { Bitmap.createScaledBitmap(it, it.width / 6, it.height / 6, true).asImageBitmap() }
        loading.value = true
        text.value = "Analisando a tela…"
        attach()
    }

    fun showText(t: String) {
        loading.value = false
        text.value = t
        attach()
    }

    val isShowing get() = root != null

    private fun attach() {
        if (root != null || wm == null) return
        val o = OverlayOwner().also { it.start() }
        val v = ComposeView(ctx).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent { AnswerCard(text.value, loading.value, thumb.value, onClose = { hide(); onClosed() }, onAsk = { hide(); onAskMore(); onClosed() }, onSave = onSave) }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM }
        try {
            wm.addView(v, lp); root = v; owner = o
        } catch (e: Exception) {
            o.stop()
        }
    }

    fun hide() {
        root?.let { runCatching { wm?.removeView(it) } }
        owner?.stop()
        root = null; owner = null
    }
}

@Composable
private fun AnswerCard(
    text: String,
    loading: Boolean,
    thumb: ImageBitmap?,
    onClose: () -> Unit,
    onAsk: () -> Unit,
    onSave: () -> Unit,
) {
    var saved by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(12.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF21C1C1E), Color(0xF70E0E0F))))
            .border(1.dp, Hub.Purple.copy(alpha = 0.5f), RoundedCornerShape(30.dp))
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (thumb != null) {
                androidx.compose.foundation.Image(
                    thumb, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 34.dp, height = 60.dp).clip(RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("ANÁLISE DA TELA", color = Hub.Purple, fontSize = 11.sp, letterSpacing = 1.5.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                Text(if (loading) "Lendo o print com a IA…" else "Galvas Hub", color = Hub.Muted, fontSize = 12.sp)
            }
            Icon(Icons.Rounded.Close, "Fechar", tint = Color.White,
                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF2A2A2C)).clickable(onClick = onClose).padding(7.dp))
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
            Text(text, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
        }
        if (!loading) {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OverlayPill("Perguntar mais", Icons.Rounded.Mic, Color.White, Color.Black, Modifier.weight(1f), onAsk)
                OverlayPill(if (saved) "Salvo" else "Salvar print", Icons.Rounded.Download, Color(0xFF2A2A2C), Color.White, Modifier.weight(1f)) {
                    if (!saved) { onSave(); saved = true }
                }
            }
        }
    }
}

@Composable
private fun OverlayPill(text: String, icon: ImageVector, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(CircleShape).background(bg).clickable(onClick = onClick).padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
