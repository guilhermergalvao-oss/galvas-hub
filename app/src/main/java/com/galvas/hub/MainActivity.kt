package com.galvas.hub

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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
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
        Reminders.schedule(this)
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
        vm.steps.start()
        vm.refreshAgenda()
        vm.refreshWeather()
    }

    override fun onPause() {
        super.onPause()
        vm.steps.stop()
    }
}

private val tabs = listOf(
    Icons.Rounded.Home to "Início",
    Icons.Rounded.MusicNote to "Música",
    Icons.Rounded.Checklist to "Tarefas",
    Icons.Rounded.LocalFireDepartment to "Hábitos",
    Icons.Rounded.GraphicEq to "Assistente",
)
private val accents = listOf(Hub.Orange, Hub.Green, Hub.Blue, Hub.Pink, Hub.Purple, Hub.Yellow, Hub.Blue)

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

    HubBackground(accents[tab]) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.97f)) togetherWith fadeOut(tween(180))
            },
            label = "tabs",
            modifier = Modifier.fillMaxSize(),
        ) { t ->
            when (t) {
                0 -> HomeScreen(vm, battery, media) { tab = it }
                1 -> MusicScreen(media)
                2 -> TasksScreen(vm)
                3 -> HabitsScreen(vm)
                5 -> GalleryScreen { tab = 0 }
                6 -> NavScreen(vm) { tab = 0 }
                else -> AssistantScreen(vm)
            }
        }
        Box(Modifier.align(Alignment.BottomCenter)) {
            EdgeNav(tabs, tab, { tab = it })
        }

        // Efeito quando o notebook abre o Hub
        MigrationOverlay()
    }

    // Notebook mudou tarefas/hábitos/notas → recarrega aqui
    val dv = com.galvas.hub.system.DesktopLink.dataVersion
    LaunchedEffect(dv) { if (dv > 0) vm.reload() }
}
