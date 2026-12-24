package com.galvas.hub

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.galvas.hub.data.*
import com.galvas.hub.system.*
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.screens.*
import com.galvas.hub.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Abre as telas de verdade, toca nos botões e (com HUB_SAIDA=<pasta>) salva o retrato delas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h800dp-xhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun shot(name: String) = System.getenv("HUB_SAIDA")?.let { d ->
        val v = ui.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun vm(): HubViewModel {
        val st = Store(ui.activity); val d = java.time.LocalDate.now().toEpochDay()
        st.saveTasks(listOf(Task(1, "Estudar para a prova de elétrica"), Task(2, "Lavar o tênis"), Task(3, "Comprar presente", true)))
        st.saveNotes(listOf(Note(1, "Ideia: post com estrela de papel", System.currentTimeMillis())))
        st.saveHabits(listOf(Habit(1, "Beber água", 0xFF3B9BFF, (0..5).map { d - it }.toSet(), "💧"), Habit(2, "Treinar", 0xFFFF6A1A, setOf(d - 1, d - 3), "🏋️")))
        return HubViewModel(ui.activity.application).apply {
            weather.value = Weather("Sinop", 31, 34, 62, 2, 34, 23, 40, listOf("14h", "15h", "16h", "17h", "18h", "19h").mapIndexed { i, h -> HourTemp(h, 32 - i, listOf(1, 2, 3, 61, 61, 3)[i]) })
        }
    }
    private fun show(accent: Color, tab: Int = 0, c: @Composable () -> Unit) { ui.mainClock.autoAdvance = false; ui.setContent { HubTheme { HubBackground(accent) { c() } } }; settle() }
    private fun settle() { repeat(12) { ui.mainClock.advanceTimeBy(120); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(15) } }

    @Test fun inicio() {
        val m = vm(); show(Hub.Orange) { HomeScreen(m, BatteryInfo(72, 31f), MediaState()) {} }
        shot("inicio1"); for (i in 2..4) { ui.onAllNodes(hasScrollAction())[0].performTouchInput { swipeUp(bottom * 0.9f, bottom * 0.1f, 400) }; settle(); shot("inicio$i") }
    }
    @Test fun arrumarInicio() {
        val m = vm(); show(Hub.Orange) { HomeScreen(m, BatteryInfo(72, 31f), MediaState()) {} }
        ui.onNodeWithContentDescription("Arrumar a tela inicial").performClick(); settle(); shot("arrumar1")
        ui.onNodeWithContentDescription("Esconder Clima").performClick(); settle()
        assertTrue("clima" in m.home.value.hidden)
        // arrasta "Música" (4º) para o topo
        val h = with(ui.density) { 66 * density }
        ui.onNodeWithContentDescription("Mover Música").performTouchInput {
            down(center); repeat(40) { moveBy(androidx.compose.ui.geometry.Offset(0f, -h * 3.2f / 40)); advanceEventTime(16) }
        }
        settle(); shot("arrumar2")
        ui.onNodeWithContentDescription("Mover Música").performTouchInput { up() }; settle()
        assertEquals("musica", m.home.value.order.first())
        ui.onNodeWithText("Pronto").performClick(); settle(); shot("arrumar3")
        ui.onNodeWithText("Controlar a música").assertExists(); ui.onNodeWithText("Parcialmente nublado").assertDoesNotExist()
        // continua assim ao abrir de novo e depois de restaurar um backup
        assertEquals(m.home.value, HubViewModel(ui.activity.application).home.value)
        val copy = m.exportJson(); val wanted = m.home.value
        m.setHome(HomeLayout()); assertTrue(m.importJson(copy)); assertEquals(wanted, m.home.value)
    }
    @Test fun musica() { show(Hub.Green) { MusicScreen(MediaState()) {} }; ui.onNodeWithText("Abrir o Spotify").assertExists(); shot("musica") }
    @Test fun musicaTocando() {
        val art = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { android.graphics.Canvas(this).run { drawColor(0xFF1B2A6B.toInt()); drawCircle(150f, 150f, 90f, android.graphics.Paint().apply { color = 0xFFFF7A3D.toInt() }) } }
        val st = MediaState().apply { now = NowPlaying("Nome da música", "Nome do artista", art.asImageBitmap(), 200_000, 73_000, true, coverPalette(art)) }
        show(Hub.Green) { MusicScreen(st) {} }; shot("musica2"); ui.onNodeWithText("1:13").assertExists(); ui.onNodeWithText("3:20").assertExists()
    }
    @Test fun extras() {
        show(Hub.Orange) { ExtrasScreen {} }; ui.onNodeWithText("Extras desligados").assertExists(); shot("extras1")
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true); Turbo.set(ui.activity, true)
        assertTrue(Turbo.active(ui.activity))
    }
    @Test fun extrasLigados() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true); Turbo.set(ui.activity, true)
        org.robolectric.Shadows.shadowOf(ui.activity.getSystemService(android.app.AppOpsManager::class.java))
            .setMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), ui.activity.packageName, android.app.AppOpsManager.MODE_IGNORED)
        show(Hub.Orange) { ExtrasScreen {} }; ui.onNodeWithText("Liberar").assertExists(); ui.onNodeWithText("Liberado").assertExists(); shot("extras2")
        ui.onAllNodes(hasScrollAction())[0].performTouchInput { swipeUp(bottom * 0.9f, bottom * 0.1f, 400) }; settle(); shot("extras3")
    }
    @Test fun barraLateral() {
        vm(); val open = androidx.compose.runtime.mutableStateOf(true); Store(ui.activity).putLong("edgeMode", 0)
        show(Hub.Blue) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.CenterEnd) { EdgeContent(ui.activity, open) } }
        shot("barra1"); ui.onAllNodes(hasClickAction())[2].performClick(); settle(); shot("barra2")
        ui.onAllNodes(hasClickAction())[1].performClick(); settle(); shot("barra3")
    }
    @Test fun tarefas() { val m = vm(); show(Hub.Blue) { TasksScreen(m) }; shot("tarefas") }
    @Test fun habitos() { val m = vm(); show(Hub.Pink) { HabitsScreen(m) }; shot("habitos") }
    @Test fun assistente() { val m = vm(); show(Hub.Purple) { AssistantScreen(m) }; shot("assistente") }
    @Test fun mais() { show(Hub.Purple) { MoreScreen {} }; shot("mais") }
    @Test fun foco() { val m = vm(); show(Hub.Purple) { FocusScreen(m) {} }; shot("foco") }
    @Test fun gastos() { show(Hub.Green) { ExpensesScreen({}) {} }; shot("gastos") }
    @Test fun rotina() { val m = vm(); show(Hub.Yellow) { RoutineScreen(m) {} }; shot("rotina") }
    @Test fun bolsa() { show(Hub.Green) { MarketScreen {} }; shot("bolsa") }
    @Test fun cofre() { show(Hub.Pink) { VaultScreen {} }; shot("cofre") }
    @Test fun desafios() { show(Hub.Orange) { ChallengeScreen {} }; shot("desafios") }
    @Test fun diario() { show(Hub.Purple) { DiaryScreen {} }; shot("diario") }
    @Test fun documentos() { show(Hub.Blue) { DocsScreen({}, {}) }; shot("documentos") }
    @Test fun prova() { show(Hub.Blue) { ExamScreen({}, {}) }; shot("prova") }
}
