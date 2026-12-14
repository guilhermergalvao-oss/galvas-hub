package com.galvas.hub

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.galvas.hub.data.ChatMsg
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.data.Store
import com.galvas.hub.system.AssistantNotify
import com.galvas.hub.system.Launch
import com.galvas.hub.system.ReplyMode
import com.galvas.hub.ui.face.FaceMode
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.HubTheme
import com.galvas.hub.ui.theme.OWNER
import com.galvas.hub.voice.Ai
import com.galvas.hub.voice.CommandEngine
import com.galvas.hub.voice.VoiceController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Assistente "de qualquer lugar": abre por cima do app que você estiver usando,
 * com o rosto em colagem ocupando a parte de cima da tela. Toque fora para fechar.
 */
class AssistActivity : ComponentActivity() {
    private val vm: HubViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val briefing = intent?.getBooleanExtra("briefing", false) == true
        setContent { HubTheme { AssistOverlay(vm, briefing) { finish() } } }
    }
}

@Composable
private fun AssistOverlay(vm: HubViewModel, briefing: Boolean = false, close: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val engine = remember { CommandEngine(ctx, vm) }
    val voice = remember { VoiceController(ctx) }
    val scope = rememberCoroutineScope()
    var reply by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var sad by remember { mutableStateOf(false) }
    var lastActive by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(Unit) { onDispose { voice.release() } }

    fun deliver(q: String, r: String) {
        reply = r
        sad = r == CommandEngine.UNKNOWN || r.contains("erro", true) || r.startsWith("Sem internet") || r.startsWith("Não consegui")
        vm.chat.add(ChatMsg(true, q)); vm.chat.add(ChatMsg(false, r))
        if (ReplyMode.shouldNotify(ctx, ReplyMode.get(store))) AssistantNotify.reply(ctx, q, r) else voice.speak(r)
        lastActive = System.currentTimeMillis()
    }

    fun answer(q: String) {
        lastActive = System.currentTimeMillis()
        val r = engine.handle(q)
        if (r == CommandEngine.UNKNOWN && Ai.hasKey(store)) {
            thinking = true
            reply = "…"
            scope.launch {
                val ai = Ai.ask(store, vm, vm.chat.toList(), q)
                thinking = false
                deliver(q, ai)
            }
        } else deliver(q, r)
    }

    voice.onFinal = { answer(it) }
    voice.onFail = { reply = it; sad = true; lastActive = System.currentTimeMillis() }

    // começa ouvindo assim que abre (ou, de manhã, fala o resumo do dia)
    LaunchedEffect(Unit) {
        if (briefing) {
            thinking = true
            vm.refreshWeather(); vm.refreshAgenda()
            var waited = 0
            while (vm.weather.value == null && waited < 5000) { delay(250); waited += 250 }
            delay(600) // dá tempo da voz do celular ficar pronta
            val text = com.galvas.hub.system.Briefing.text(ctx, vm)
            thinking = false
            reply = text; sad = false
            voice.speak(text)
            lastActive = System.currentTimeMillis()
            return@LaunchedEffect
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            delay(350); voice.start()
        } else {
            reply = "Abra o Galvas Hub uma vez e permita o microfone."
        }
    }
    // fecha sozinho depois de um tempo parado
    LaunchedEffect(lastActive, voice.listening, voice.speaking, thinking) {
        if (!voice.listening && !voice.speaking && !thinking) { delay(9000); close() }
    }

    val mode = when {
        voice.speaking -> FaceMode.SPEAKING
        thinking -> FaceMode.THINKING
        voice.listening -> FaceMode.LISTENING
        else -> FaceMode.IDLE
    }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
    ) {
        AnimatedVisibility(shown, enter = slideInVertically(tween(420)) { -it } + fadeIn()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xF20B0B0C), Color(0xE6141416))))
                    .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("GALVAS HUB", color = Hub.Muted, fontSize = 11.sp, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
                    SmallBtn(Icons.Rounded.OpenInFull) { ctx.startActivity(Launch.tab(ctx, 4)); close() }
                    Spacer(Modifier.width(8.dp))
                    SmallBtn(Icons.Rounded.Close) { close() }
                }
                com.galvas.hub.ui.face.FlameCharacter(
                    Modifier.weight(1f).fillMaxWidth(),
                    mode = mode,
                    sad = sad,
                    level = if (mode == FaceMode.LISTENING) voice.level else 0f,
                    wordTick = voice.wordTick,
                )
                Text(
                    when {
                        voice.listening && voice.partial.isNotBlank() -> voice.partial
                        voice.listening -> "Pode falar, $OWNER…"
                        reply.isNotBlank() -> reply
                        else -> "Toque no microfone"
                    },
                    color = Color.White, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                    maxLines = if (briefing) 8 else 4, fontSize = if (briefing) 15.sp else 17.sp,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(if (voice.listening) Hub.Purple else Color.White)
                        .clickable { if (voice.listening) voice.stop() else voice.start() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (voice.listening) Icons.Rounded.Stop else Icons.Rounded.Mic, "Microfone",
                        tint = if (voice.listening) Color.White else Color.Black, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

@Composable
private fun SmallBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF232325)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}
