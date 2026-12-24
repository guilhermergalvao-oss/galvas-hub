package com.galvas.cam

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

    private val scenes = listOf(
        Scene(listOf(Doll(200f, 780f, 600f, 0xFFC81420.toInt()), Doll(400f, 780f, 580f, 0xFF2D62B8.toInt()))), Scene(emptyList(), 800, 600, 0xFF8FA6B5.toInt()),
        Scene(listOf(Doll(300f, 740f, 560f, 0xFFE8A81C.toInt(), armsUp = true)), wall = 0xFFC9C2B6.toInt()), Scene(listOf(Doll(300f, 760f, 600f, 0xFF2F6B4A.toInt(), lean = 0.2f)), wall = 0xFFA03038.toInt()),
    )
    private fun file(b: Bitmap) = android.net.Uri.fromFile(File.createTempFile("foto", ".jpg").apply { outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) } })
    /** Espera o trabalho de fundo; o "carregando" gira para sempre, então o relógio anda na mão. */
    private fun wait(st: Studio, ok: () -> Boolean) {
        ui.mainClock.autoAdvance = false
        val limit = System.currentTimeMillis() + 40_000
        while (!ok() || st.cutting || st.loading) { assertTrue("demorou demais", System.currentTimeMillis() < limit); ui.mainClock.advanceTimeBy(100); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(20) }
        ui.mainClock.autoAdvance = true; ui.waitForIdle()
    }
    private val canvas get() = ui.onNodeWithContentDescription("Página do post", substring = true)

    @Test fun editor() {
        val st = Studio(DollVision(scenes)); val files = scenes.map { file(it.photo) }
        ui.mainClock.autoAdvance = false
        show { PostScreen(st, files, {}) }
        wait(st) { st.page != null }
        assertEquals(5, st.pages.size); shot("editor")
        // camadas: esconder, desfazer e mudar a ordem
        ui.onNodeWithText("Camadas").performClick(); ui.waitForIdle(); shot("camadas")
        ui.onNodeWithContentDescription("Esconder Estrelas").performClick(); ui.waitForIdle(); assertTrue("estrelas" in st.page!!.hidden)
        ui.onNodeWithContentDescription("Desfazer").performClick(); ui.waitForIdle(); assertFalse("estrelas" in st.page!!.hidden)
        ui.onNodeWithContentDescription("Mandar Estrelas para trás").performClick(); ui.waitForIdle(); assertTrue(st.page!!.order.indexOf("estrelas") < st.page!!.order.indexOf("foto2"))
        // arrastar leva a caixa; "Enquadrar a foto" mexe por dentro
        val a = androidx.compose.ui.geometry.Offset(200f, 60f)
        canvas.performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.15f, height * 0.9f)) }; ui.waitForIdle()
        ui.onNodeWithText("Trocar foto").assertExists(); shot("foto")
        canvas.performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, height * 0.85f), androidx.compose.ui.geometry.Offset(centerX - 60f, height * 0.75f)) }
        ui.waitForIdle(); val m = st.page!!.adjust["foto2"]!!; assertTrue("$m", m.dx < -50 && m.dy < -50 && m.fx == null)
        ui.onNodeWithText("Enquadrar a foto").performClick(); canvas.performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX - a.x / 10, height * 0.8f), androidx.compose.ui.geometry.Offset(centerX - 60f, height * 0.7f)) }
        ui.waitForIdle(); val n = st.page!!.adjust["foto2"]!!; assertEquals(m.dx, n.dx, 0.01f); assertNotNull(n.fx)
        ui.onNodeWithContentDescription("Pronto").performClick(); ui.waitForIdle()
        // adicionar uma peça: entra na frente e já escolhida
        ui.onNodeWithText("Adicionar").performClick(); ui.waitForIdle(); shot("adicionar")
        ui.onNodeWithText("Texto de pincel").performClick(); wait(st) { true }; assertEquals("pincel", st.page!!.extras.single().sticker); shot("peca_nova")
        ui.onNodeWithText("Mudar texto").assertExists(); ui.onNodeWithContentDescription("Pronto").performClick(); ui.waitForIdle()
        ui.onNodeWithText("Cor").performClick(); ui.waitForIdle(); shot("cor")
        ui.onNodeWithContentDescription("Página 2").performClick(); ui.waitForIdle(); assertEquals(1, st.current)
    }

    @Test fun duasPessoas() {
        val st = Studio(DollVision(scenes)); ui.mainClock.autoAdvance = false; val f = listOf(file(scenes[0].photo))
        show { PostScreen(st, f, {}) }; wait(st) { st.page != null }
        val before = st.pages.size; shot("duas_pessoas")
        ui.onNodeWithText("Fazer uma página de cada").performScrollTo().performClick(); wait(st) { st.pages.size == before + 2 }
        val id = st.pages[0].photos[0]; assertEquals(listOf(null, 0, 1), st.pages.take(3).map { it.who[id] }); assertTrue(st.shots[id]!!.clean.keys.containsAll(listOf(100, 101)))
        ui.onNodeWithContentDescription("Página 2").performClick(); ui.waitForIdle(); shot("so_uma")
    }

    @Test fun trocarEVestir() {
        val st = Studio(DollVision(scenes)); ui.mainClock.autoAdvance = false
        show { PostScreen(st, emptyList(), {}) }; val ctx = ui.activity
        ui.runOnUiThread { st.swapInto(ctx, file(scenes[0].photo), file(scenes[3].photo)) }; wait(st) { st.page != null }
        assertEquals("troca", st.page!!.template); assertTrue(st.shots[st.page!!.photos[0]]!!.clean.containsKey(0)); shot("trocar")
        ui.onNodeWithText("Pessoa 2").performClick(); wait(st) { st.page!!.target == 1 }; assertTrue(st.shots[st.page!!.photos[0]]!!.clean.containsKey(1))
        ui.runOnUiThread { st.like(ctx, "estrela", 0xFF1B2238.toInt(), listOf(file(scenes[3].photo))) }; wait(st) { st.page?.template == "estrela" }; assertEquals(0xFF1B2238.toInt(), st.page!!.accent); shot("igual")
        ui.runOnUiThread { st.dress(ctx, file(lookPhoto()), file(scenes[3].photo)) }; wait(st) { st.page?.template == "vestir" }
        assertEquals(4, st.page!!.photos.size); ui.onNodeWithText("Camadas").performClick(); ui.waitForIdle(); shot("vestir")
        ui.onNodeWithText("Parte de cima").performClick(); ui.waitForIdle(); ui.onNodeWithText("Acessório").performScrollTo().performClick(); wait(st) { st.shots[st.page!!.photos.last()]?.garment?.kind == com.galvas.cam.core.Wear.Extra }
    }

    @Test fun referencias() {
        show { com.galvas.cam.refs.RefsScreen({}) { _, _, _ -> } }; val refs = com.galvas.cam.refs.Refs; assertEquals("estrela", refs.recipe(File("a_ref23.jpg"))?.template); assertNull(refs.recipe(File("r_1_000.jpg"))); (1..31).mapNotNull { refs.recipe(File("a_ref%02d.jpg".format(it))) }.forEach { assertEquals(it.template, com.galvas.cam.post.Templates.byId(it.template).id) }; val n = runBlockingLoad()
        kotlinx.coroutines.runBlocking { assertEquals(2, refs.add(ui.activity, listOf(file(scenes[0].photo), file(scenes[2].photo)))) }
        ui.waitUntil(5000) { refs.items.size == n + 2 }; repeat(40) { ui.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(25) }; shot("referencias")
        ui.onAllNodesWithContentDescription("Referência")[0].performClick(); ui.waitForIdle(); shot("referencia")
        ui.onNodeWithText("Copiar a pose").assertHasClickAction(); ui.onNodeWithText("Vestir este look").assertExists()
        ui.onNodeWithText("Refazer comigo (com IA)").assertHasClickAction()
        val sent = kotlinx.coroutines.runBlocking { com.galvas.cam.refs.Remake.files(ui.activity, refs.items.first(), listOf(file(scenes[2].photo), file(scenes[3].photo))) }!!
        assertEquals(listOf("eu_1.jpg", "eu_2.jpg", "referencia.jpg"), sent.map { it.name }); assertTrue(sent.all { it.length() > 1000 })
        val send = com.galvas.cam.refs.Remake.intent(ui.activity, sent)
        @Suppress("DEPRECATION") val uris = send.getParcelableArrayListExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)!!
        assertEquals(3, uris.size); assertTrue(uris.all { it.scheme == "content" && ui.activity.contentResolver.openInputStream(it)!!.use { s -> s.read() } == 0xFF }); assertEquals(3, send.clipData!!.itemCount)
        val f = refs.items.first(); kotlinx.coroutines.runBlocking { refs.delete(ui.activity, f) }; assertFalse(f.exists())
    }
    @Test fun pedidoParaIa() { show { com.galvas.cam.refs.RemakeDialog({}) {} }; ui.onNodeWithText("Abrir na IA").assertExists(); shot("pedido") }
    private fun runBlockingLoad() = kotlinx.coroutines.runBlocking { com.galvas.cam.refs.Refs.load(ui.activity); com.galvas.cam.refs.Refs.items.size }

    @Test fun inicioDoPost() { show { PostScreen(Studio(), emptyList(), {}) }; ui.waitForIdle(); shot("criar"); ui.onNodeWithText("Escolher fotos do celular").assertHasClickAction() }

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
        com.galvas.cam.refs.Refs.ghost = File("/tmp/nada.jpg")
        show { CameraScreen(MutableSharedFlow(), {}, {}) }
        ui.waitForIdle(); shot("camera")
        ui.onNodeWithContentDescription("Tirar foto").assertExists(); ui.onNodeWithContentDescription("Tirar referência").performClick(); ui.waitForIdle(); assertNull(com.galvas.cam.refs.Refs.ghost)
        ui.onNodeWithText("Vídeo").performClick(); ui.waitForIdle()
        ui.onNodeWithContentDescription("Gravar vídeo").assertExists()
    }
}
