package com.galvas.cam

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.galvas.cam.camera.CameraScreen
import com.galvas.cam.camera.GuideCard
import com.galvas.cam.core.Advice
import com.galvas.cam.core.Tip
import com.galvas.cam.gallery.GalleryScreen
import com.galvas.cam.post.PostScreen
import com.galvas.cam.post.Studio
import com.galvas.cam.ui.Cam
import com.galvas.cam.ui.CamTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Abre as telas de verdade, toca nos botões e (com CAM_SAIDA) salva o retrato delas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h800dp-xhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun shot(name: String) = System.getenv("CAM_SAIDA")?.let { d ->
        val v = ui.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(d).mkdirs(); File(d, "tela_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun show(c: @Composable () -> Unit) = ui.setContent { CamTheme { Box(Modifier.fillMaxSize().background(Cam.Bg)) { c() } } }

    @Test fun editor() {
        val dir = System.getenv("CAM_FOTOS")?.let(::File)
        val files = dir?.listFiles()?.filter { it.name.endsWith(".jpg") }?.sorted() ?: List(4) { i ->
            File.createTempFile("foto$i", ".jpg").apply { outputStream().use { o -> Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFC81420.toInt() + i * 40) }.compress(Bitmap.CompressFormat.JPEG, 90, o) } }
        }
        // recorte pronto no lugar do Google Play, que não existe aqui
        val st = Studio { _, b ->
            dir?.listFiles()?.filter { it.name.endsWith("_cut.png") }?.map { android.graphics.BitmapFactory.decodeFile(it.path) }
                ?.firstOrNull { it.width == b.width && it.height == b.height }?.let { c -> com.galvas.cam.post.Cutout.bounds(c)?.let { c to it } }
        }
        ui.mainClock.autoAdvance = false // o "carregando" gira para sempre, então o relógio anda na mão
        show { val ctx = LocalContext.current; PostScreen(st, files.map { android.net.Uri.fromFile(it) }) {} ; ctx.hashCode() }
        val limit = System.currentTimeMillis() + 20_000
        while ((st.page == null || st.cutting) && System.currentTimeMillis() < limit) { ui.mainClock.advanceTimeBy(100); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
        ui.mainClock.autoAdvance = true
        assertEquals(5, st.pages.size)
        ui.waitForIdle(); shot("editor")
        ui.onNodeWithText("Cor").performClick(); ui.waitForIdle(); shot("cor")
        ui.onNodeWithText("Peças").performClick(); ui.waitForIdle()
        ui.onNodeWithText("Estrelas").performClick(); ui.waitForIdle(); assertTrue("estrelas" in st.page!!.hidden)
        ui.onNodeWithContentDescription("Desfazer").performClick(); ui.waitForIdle(); assertFalse("estrelas" in st.page!!.hidden)
        // tocar na foto abre as ações; arrastar enquadra
        val canvas = ui.onNodeWithContentDescription("Página do post", substring = true)
        canvas.performTouchInput { click(androidx.compose.ui.geometry.Offset(centerX, height * 0.8f)) }
        ui.onNodeWithText("Trocar foto").assertExists(); shot("foto")
        canvas.performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, height * 0.8f), androidx.compose.ui.geometry.Offset(centerX - 60f, height * 0.7f)) }
        ui.waitForIdle(); assertNotNull(st.page!!.adjust["foto2"])
        ui.onNodeWithContentDescription("Pronto").performClick()
        ui.onNodeWithText("Formato").performClick(); ui.onNodeWithText("Story 9:16").performClick(); ui.waitForIdle(); shot("story")
        ui.onNodeWithContentDescription("Página 2").performClick(); ui.waitForIdle(); assertEquals(1, st.current)
    }

    @Test fun inicioDoPost() { show { PostScreen(Studio(), emptyList()) {} }; ui.waitForIdle(); shot("criar"); ui.onNodeWithText("Escolher fotos do celular").assertHasClickAction() }

    @Test fun galeriaVazia() { show { GalleryScreen({}, { _, _ -> }) {} }; ui.waitUntil(5000) { com.galvas.cam.media.Library.loaded }; ui.waitForIdle(); shot("galeria"); ui.onNodeWithText("Criar post").assertHasClickAction() }

    @Test fun dicas() {
        show { Column(Modifier.padding(top = 40.dp)) {
            GuideCard(Advice(Tip.MOVE, "Vire o celular um pouco para a esquerda", 71, null, 0f, 0f)) {}
            GuideCard(Advice(Tip.ZOOM, "Aproxime com o zoom", 82, null, 0f, 0f, 1.6f)) {}
            GuideCard(Advice(Tip.READY, "Perfeito. Pode tirar!", 97, null, 0f, 0f)) {}
        } }
        shot("dicas")
    }

    /** Aqui não existe câmera: a tela tem que abrir assim mesmo, com os botões no lugar e sem travar. */
    @Test fun cameraSemCamera() {
        show { CameraScreen(MutableSharedFlow(), {}, {}) }
        ui.waitForIdle(); shot("camera")
        ui.onNodeWithContentDescription("Tirar foto").assertExists()
        ui.onNodeWithText("Vídeo").performClick(); ui.waitForIdle()
        ui.onNodeWithContentDescription("Gravar vídeo").assertExists()
    }
}
