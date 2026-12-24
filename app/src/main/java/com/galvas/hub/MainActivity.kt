package com.galvas.hub

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.Manifest
import android.os.Build
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.system.HubWidget
import com.galvas.hub.system.Launch
import com.galvas.hub.system.Reminders
import com.galvas.hub.system.rememberBattery
import com.galvas.hub.system.rememberMedia
import com.galvas.hub.ui.components.EdgeNav
import com.galvas.hub.ui.components.HubBackground
import com.galvas.hub.ui.screens.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.HubTheme

class MainActivity : ComponentActivity() {
    private val vm: HubViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        com.galvas.hub.system.Music.start(this)
        // lembretes e backup: marcados depois que a tela já abriu, para o app abrir mais rápido
        val app = applicationContext
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.delay(1500)
            Reminders.schedule(app)
            com.galvas.hub.system.Backup.schedule(app)
            com.galvas.hub.system.Challenges.schedule(app)
            com.galvas.hub.system.Exam.schedule(app)
        }
        setContent {
            HubTheme {
                // tela fica ligada se você pediu, ou enquanto estiver navegando
                val keepOn = vm.keepScreenOn.value || vm.nav.active
                LaunchedEffect(keepOn) {
                    if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                HubApp(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Widget, atalho "Falar", bloco rápido ou botão de assistente abrem o app já ouvindo. */
    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val listen = i.getBooleanExtra(Launch.EXTRA_LISTEN, false) ||
            i.getStringExtra(Launch.EXTRA_LISTEN) == "true" ||
            i.action == Intent.ACTION_ASSIST
        if (listen) {
            vm.requestedTab.value = 4
            vm.autoListen.value = true
        } else if (i.hasExtra(Launch.EXTRA_TAB)) {
            vm.requestedTab.value = i.getIntExtra(Launch.EXTRA_TAB, 0)
        }
    }

    override fun onStop() {
        super.onStop()
        HubWidget.updateAll(this)
    }

    private var lastUpdateCheck = 0L

    override fun onResume() {
        super.onResume()
        // confere versão nova no máximo a cada 30 min
        if (System.currentTimeMillis() - lastUpdateCheck > 30 * 60_000) {
            lastUpdateCheck = System.currentTimeMillis()
            com.galvas.hub.system.Updater.check()
        }
        com.galvas.hub.system.Turbo.sync(this) // extras (barra lateral…), se você ligou
        vm.steps.start()
        vm.refreshAgenda()
        vm.refreshWeather()
        // resumo da manhã: na primeira vez que o app abre no horário escolhido
        com.galvas.hub.system.Briefing.onUnlock(this)
    }

    override fun onPause() {
        super.onPause()
        vm.steps.stop()
    }
}

/** Telas do app. As 6 primeiras ficam na barra de baixo; as outras abrem pela aba "Mais". */
object Tabs {
    const val HOME = 0; const val MUSIC = 1; const val TASKS = 2; const val HABITS = 3; const val VOICE = 4; const val MORE = 5
    const val GALLERY = 10; const val NAV = 11; const val MARKET = 12; const val VAULT = 13; const val DIAG = 14
    const val EXTRAS = 15
    const val FOCUS = 17; const val EXPENSES = 18; const val DOCS = 19; const val ROUTINE = 20; const val COLLAGE = 21; const val CHALLENGES = 22; const val EXAM = 23; const val DIARY = 24
    val bar = listOf(HOME, MUSIC, TASKS, HABITS, VOICE, MORE)
}

private val tabs = listOf(
    Icons.Rounded.Home to "Início",
    Icons.Rounded.MusicNote to "Música",
    Icons.Rounded.Checklist to "Tarefas",
    Icons.Rounded.LocalFireDepartment to "Hábitos",
    Icons.Rounded.GraphicEq to "Assistente",
    Icons.Rounded.GridView to "Mais",
)
private fun accentFor(tab: Int) = when (tab) {
    Tabs.HOME -> Hub.Orange; Tabs.MUSIC -> Hub.Green; Tabs.TASKS -> Hub.Blue; Tabs.HABITS -> Hub.Pink
    Tabs.VOICE -> Hub.Purple; Tabs.MARKET -> Hub.Green; Tabs.VAULT -> Hub.Pink; Tabs.DIAG -> Hub.Yellow
    Tabs.GALLERY -> Hub.Yellow; Tabs.NAV -> Hub.Blue; Tabs.EXTRAS -> Hub.Orange
    Tabs.FOCUS -> Hub.Purple; Tabs.EXPENSES -> Hub.Green; Tabs.DOCS -> Hub.Blue; Tabs.ROUTINE -> Hub.Yellow; Tabs.COLLAGE -> Hub.Pink; Tabs.CHALLENGES -> Hub.Orange; Tabs.EXAM -> Hub.Blue; Tabs.DIARY -> Hub.Purple
    else -> Hub.Purple
}
/** Ordem para saber se a transição vai para a direita ou para a esquerda. */
private fun order(tab: Int) = Tabs.bar.indexOf(tab).takeIf { it >= 0 } ?: (6 + tab)

@Composable
fun HubApp(vm: HubViewModel) {
    var tab by rememberSaveable { mutableStateOf(0) }

    // Pede microfone e contador de passos na primeira abertura
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.steps.start()
        vm.refreshWeather(force = true)
        vm.refreshAgenda()
    }
    LaunchedEffect(Unit) {
        val list = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_CALENDAR,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) list += Manifest.permission.ACTIVITY_RECOGNITION
        if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
        perms.launch(list.toTypedArray())
    }

    // Pedido vindo do widget / atalho / notificação
    val req = vm.requestedTab.value
    LaunchedEffect(req) {
        if (req != null) { tab = req; vm.requestedTab.value = null }
    }

    val battery = rememberBattery()
    val media = rememberMedia()

    // voltar do celular: das telas extras volta para "Mais", das abas volta para o Início
    androidx.activity.compose.BackHandler(enabled = tab != Tabs.HOME) {
        tab = if (tab >= 10) Tabs.MORE else Tabs.HOME
    }

    HubBackground(accentFor(tab)) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                // desliza para o lado da aba escolhida, com um leve fade
                val dir = if (order(targetState) > order(initialState)) 1 else -1
                (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { dir * it / 3 } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(320, easing = FastOutSlowInEasing)) { -dir * it / 3 } + fadeOut(tween(200)))
            },
            label = "tabs",
            modifier = Modifier.fillMaxSize(),
        ) { t ->
            when (t) {
                0 -> HomeScreen(vm, battery, media) { tab = it }
                1 -> MusicScreen(media) { tab = Tabs.EXTRAS }
                2 -> TasksScreen(vm)
                3 -> HabitsScreen(vm)
                Tabs.MORE -> MoreScreen { tab = it }
                Tabs.GALLERY -> GalleryScreen { tab = Tabs.MORE }
                Tabs.NAV -> NavScreen(vm) { tab = Tabs.MORE }
                Tabs.MARKET -> MarketScreen { tab = Tabs.MORE }
                Tabs.VAULT -> VaultScreen { tab = Tabs.MORE }
                Tabs.DIAG -> DiagnosticScreen { tab = Tabs.MORE }
                Tabs.EXTRAS -> ExtrasScreen { tab = Tabs.MORE }
                Tabs.FOCUS -> FocusScreen(vm) { tab = Tabs.MORE }
                Tabs.EXPENSES -> ExpensesScreen(onVault = { tab = Tabs.VAULT }) { tab = Tabs.MORE }
                Tabs.DOCS -> DocsScreen(onBack = { tab = Tabs.MORE }, onExam = { tab = Tabs.EXAM })
                Tabs.ROUTINE -> RoutineScreen(vm) { tab = Tabs.MORE }
                Tabs.COLLAGE -> CollageScreen { tab = Tabs.MORE }
                Tabs.CHALLENGES -> ChallengeScreen { tab = Tabs.MORE }
                Tabs.EXAM -> ExamScreen(onBack = { tab = Tabs.MORE }, onDocs = { tab = Tabs.DOCS })
                Tabs.DIARY -> DiaryScreen { tab = Tabs.MORE }
                else -> AssistantScreen(vm)
            }
        }
        Box(Modifier.align(Alignment.BottomCenter)) {
            EdgeNav(tabs, Tabs.bar.indexOf(tab), { tab = Tabs.bar[it] })
        }

        // Efeito quando o notebook abre o Hub
        MigrationOverlay()
    }

    // Notebook mudou tarefas/hábitos/notas → recarrega aqui
    val dv = com.galvas.hub.system.DesktopLink.dataVersion
    LaunchedEffect(dv) { if (dv > 0) vm.reload() }
}
