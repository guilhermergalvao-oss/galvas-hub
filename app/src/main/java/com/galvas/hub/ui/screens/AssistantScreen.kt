package com.galvas.hub.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.galvas.hub.data.ChatMsg
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.OWNER
import com.galvas.hub.data.Store
import com.galvas.hub.system.AssistantNotify
import com.galvas.hub.system.ReplyMode
import com.galvas.hub.voice.CommandEngine
import com.galvas.hub.voice.VoiceController
import kotlinx.coroutines.launch

@Composable
fun AssistantScreen(vm: HubViewModel) {
    val ctx = LocalContext.current
    val engine = remember { CommandEngine(ctx, vm) }
    val voice = remember { VoiceController(ctx) }

    val store = remember { Store(ctx) }
    var mode by remember { mutableStateOf(ReplyMode.get(store)) }

    val scope = rememberCoroutineScope()
    var aiOn by remember { mutableStateOf(com.galvas.hub.voice.Ai.hasKey(store)) }
    // último print anexado (vem do "Perguntar mais" do card de análise)
    var shotOn by remember { mutableStateOf(com.galvas.hub.system.ScreenTools.attached(ctx)) }
    LaunchedEffect(Unit) {
        while (true) { shotOn = com.galvas.hub.system.ScreenTools.attached(ctx); kotlinx.coroutines.delay(2000) }
    }

    // Fala, ou manda notificação se você não puder ouvir
    fun deliver(question: String, reply: String, spoken: Boolean) {
        if (ReplyMode.shouldNotify(ctx, mode)) AssistantNotify.reply(ctx, question, reply)
        else if (spoken) voice.speak(reply)
    }

    fun answer(text: String, spoken: Boolean) {
        val history = vm.chat.toList()
        vm.chat.add(ChatMsg(true, text))
        val reply = engine.handle(text)
        val shot = if (reply == CommandEngine.UNKNOWN && aiOn && shotOn) com.galvas.hub.system.ScreenTools.lastBase64(ctx) else null
        if (shot != null) {
            // pergunta sobre o último print (ex.: "e esse botão vermelho, o que faz?")
            val idx = vm.chat.size
            vm.chat.add(ChatMsg(false, "…"))
            scope.launch {
                val r = com.galvas.hub.voice.Ai.askImage(store, text, shot)
                if (idx < vm.chat.size) vm.chat[idx] = ChatMsg(false, r) else vm.chat.add(ChatMsg(false, r))
                deliver(text, r, spoken)
            }
        } else if (reply == CommandEngine.UNKNOWN && aiOn) {
            // não é comando do celular: pergunta para a IA
            val idx = vm.chat.size
            vm.chat.add(ChatMsg(false, "…"))
            scope.launch {
                val r = com.galvas.hub.voice.Ai.ask(store, vm, history.filter { it.text != "…" }, text)
                if (idx < vm.chat.size) vm.chat[idx] = ChatMsg(false, r) else vm.chat.add(ChatMsg(false, r))
                deliver(text, r, spoken)
            }
        } else {
            vm.chat.add(ChatMsg(false, reply))
            deliver(text, reply, spoken)
        }
    }

    voice.onFinal = { answer(it, true) }
    voice.onFail = { vm.chat.add(ChatMsg(false, it)) }
    DisposableEffect(Unit) { onDispose { voice.release() } }

    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) voice.start() else vm.chat.add(ChatMsg(false, "Sem a permissão do microfone eu não consigo te ouvir."))
    }

    fun mic() {
        if (voice.listening) { voice.stop(); return }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) voice.start()
        else micPerm.launch(Manifest.permission.RECORD_AUDIO)
    }

    // Aberto pelo widget, atalho ou bloco rápido: já começa a ouvir
    LaunchedEffect(vm.autoListen.value) {
        if (vm.autoListen.value) { vm.autoListen.value = false; mic() }
    }

    val list = rememberLazyListState()
    LaunchedEffect(vm.chat.size) { if (vm.chat.isNotEmpty()) list.animateScrollToItem(vm.chat.size + 1) }

    // estado do rosto
    val thinking = vm.chat.lastOrNull()?.let { !it.fromMe && it.text == "…" } == true
    val faceMode = when {
        voice.speaking -> com.galvas.hub.ui.face.FaceMode.SPEAKING
        thinking -> com.galvas.hub.ui.face.FaceMode.THINKING
        voice.listening -> com.galvas.hub.ui.face.FaceMode.LISTENING
        else -> com.galvas.hub.ui.face.FaceMode.IDLE
    }
    var look by remember { mutableStateOf(store.getLong("assistantLook", 0).toInt()) }
    // fica roxo/triste quando não entendeu ou deu erro
    val sad = !voice.listening && !voice.speaking && vm.chat.lastOrNull()?.let { m ->
        !m.fromMe && (m.text == CommandEngine.UNKNOWN || m.text.startsWith("Não entendi") || m.text.contains("erro", true) ||
            m.text.startsWith("Sem internet") || m.text.startsWith("Não consegui"))
    } == true
    var faceVersion by remember { mutableStateOf(com.galvas.hub.ui.face.FaceStore.version(ctx)) }
    var faceAccent by remember { mutableStateOf(com.galvas.hub.ui.face.FaceStore.accent(ctx)) }
    // o rosto encolhe quando você rola a conversa para baixo
    val scrolled = list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 60
    val faceH by androidx.compose.animation.core.animateDpAsState(if (scrolled) 140.dp else 270.dp, label = "faceH")

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(bottom = 104.dp)) {
        // ---------- rosto do assistente (fica sempre em cima) ----------
        Box(
            Modifier.fillMaxWidth().height(faceH)
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { mic() },
        ) {
            if (look == 0) {
                // personagem de fogo (imagem 1): o fogo mexe quando ele fala
                com.galvas.hub.ui.face.FlameCharacter(
                    Modifier.fillMaxSize(),
                    mode = faceMode,
                    sad = sad,
                    level = if (voice.listening) voice.level else 0f,
                    wordTick = voice.wordTick,
                )
            } else {
                com.galvas.hub.ui.face.CollageFace(
                    Modifier.fillMaxSize(),
                    mode = faceMode,
                    level = if (voice.listening) voice.level else 0f,
                    wordTick = voice.wordTick,
                    accent = faceAccent,
                    version = faceVersion,
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when {
                    voice.listening && voice.partial.isNotBlank() -> voice.partial
                    voice.listening -> "Ouvindo…"
                    thinking -> "Pensando…"
                    else -> "Olá, $OWNER"
                },
                color = Hub.Text, fontSize = if (scrolled) 18.sp else 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp,
                maxLines = 2,
            )
            if (!scrolled) Text(
                when (mode) {
                    ReplyMode.NOTIFY -> "Respostas chegam por notificação"
                    ReplyMode.AUTO -> "Toque no rosto e fale · no silencioso, respondo por notificação"
                    else -> "Toque no rosto e fale"
                },
                color = Hub.Muted, fontSize = 13.sp,
            )
        }
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(engine.help.take(6)) { s ->
                        Box(
                            Modifier.clip(CircleShape).background(Color(0xFF18181A))
                                .border(1.dp, Color(0x1FFFFFFF), CircleShape)
                                .clickable { answer(s.replaceFirstChar { it.uppercase() }, false) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) { Text(s, color = Hub.Text, fontSize = 13.sp) }
                    }
                }
            }
            item { AiCard(store, aiOn) { aiOn = it } }
            item {
                FaceCard(
                    look = look,
                    onLook = { look = it; store.putLong("assistantLook", it.toLong()) },
                    onChanged = {
                        faceVersion = com.galvas.hub.ui.face.FaceStore.version(ctx)
                        faceAccent = com.galvas.hub.ui.face.FaceStore.accent(ctx)
                    },
                )
            }
            if (shotOn) item {
                ShotChip { com.galvas.hub.system.ScreenTools.detach(ctx); shotOn = false }
            }
            items(vm.chat) { m -> Bubble(m) }
        }

        // Como responder: falar, notificar ou automático
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(CircleShape)
                .background(Color(0xFF141416)).border(1.dp, Color(0x14FFFFFF), CircleShape).padding(4.dp),
        ) {
            listOf(
                ReplyMode.SPEAK to "Falar",
                ReplyMode.AUTO to "Auto",
                ReplyMode.NOTIFY to "Notificar",
            ).forEach { (m, label) ->
                val on = mode == m
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(if (on) Color.White else Color.Transparent)
                        .clickable { mode = m; ReplyMode.set(store, m) }.padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = if (on) Color.Black else Hub.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            InputBar(hint = "Digite um comando…", onSubmit = { answer(it, false) }, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(58.dp).clip(CircleShape)
                    .background(if (voice.listening) Hub.Purple else Color.White)
                    .clickable { mic() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (voice.listening) Icons.Rounded.Stop else Icons.Rounded.Mic, "Microfone",
                    tint = if (voice.listening) Color.White else Color.Black, modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
private fun Orb(level: Float, listening: Boolean, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "orb")
    val breathe by inf.animateFloat(0.92f, 1.05f, infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "s")
    val lv by animateFloatAsState(level, tween(120), label = "lv")
    val scale = breathe + lv * 0.35f

    Box(Modifier.size(220.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = size.minDimension / 2 * 0.62f * scale
            // halo
            drawCircle(
                Brush.radialGradient(listOf(Hub.Purple.copy(alpha = if (listening) 0.55f else 0.3f), Color.Transparent), c, r * 1.6f),
                r * 1.6f, c,
            )
            // corpo com cores girando
            val rad = Math.toRadians(spin.toDouble())
            val off = Offset((kotlin.math.cos(rad) * r * 0.45f).toFloat(), (kotlin.math.sin(rad) * r * 0.45f).toFloat())
            drawCircle(Color(0xFF0B0B0C), r, c)
            drawCircle(Brush.radialGradient(listOf(Hub.Purple, Color.Transparent), c + off, r * 1.1f), r, c)
            drawCircle(Brush.radialGradient(listOf(Hub.Blue.copy(alpha = 0.8f), Color.Transparent), c - off, r * 0.9f), r, c)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), c + Offset(-r * 0.3f, -r * 0.35f), r * 0.6f), r, c)
            drawCircle(Color.White.copy(alpha = 0.18f), r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
        }
        Icon(Icons.Rounded.GraphicEq, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(34.dp))
    }
}

@Composable
private fun Bubble(m: ChatMsg) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromMe) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(
            Modifier
                .widthIn(max = 290.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 22.dp, topEnd = 22.dp,
                        bottomStart = if (m.fromMe) 22.dp else 6.dp, bottomEnd = if (m.fromMe) 6.dp else 22.dp,
                    ),
                )
                .background(if (m.fromMe) Color.White else Color(0xFF1A1A1C))
                .padding(horizontal = 16.dp, vertical = 11.dp),
        ) {
            Text(m.text, color = if (m.fromMe) Color.Black else Hub.Text, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}


/** Liga a IA de verdade (Gemini) colando a chave grátis do Google AI Studio. */
@Composable
private fun AiCard(store: Store, on: Boolean, onChange: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(com.galvas.hub.voice.Ai.model(store)) }

    GlassCard(radius = 26.dp, glow = if (on) Hub.Purple else null, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (on) Hub.Green else Hub.Faint))
            Spacer(Modifier.width(8.dp))
            Label(if (on) "IA ligada · Gemini" else "IA desligada", Hub.Text, Modifier.weight(1f))
            Text(
                if (editing) "fechar" else if (on) "ajustar" else "ligar",
                color = Hub.Purple, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CircleShape).clickable { editing = !editing }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (!on && !editing) {
            Spacer(Modifier.height(6.dp))
            Text("Com a IA, o assistente conversa sobre qualquer assunto. É grátis dentro do limite diário do Google.",
                color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        if (editing) {
            Spacer(Modifier.height(10.dp))
            Text("1. Crie sua chave grátis no Google AI Studio  2. Copie e cole aqui.", color = Hub.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            PillButton("Abrir Google AI Studio", Color(0xFF232325), Hub.Text) {
                try {
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(com.galvas.hub.voice.Ai.KEY_URL))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {}
            }
            Spacer(Modifier.height(10.dp))
            Field(key, { key = it }, if (on) "Nova chave (deixe vazio para manter)" else "Cole a chave aqui")
            Spacer(Modifier.height(8.dp))
            Field(model, { model = it }, "Modelo (padrão: ${com.galvas.hub.voice.Ai.DEFAULT_MODEL})")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (on) PillButton("Desligar IA", Color(0xFF232325), Hub.Pink, Modifier.weight(1f)) {
                    com.galvas.hub.voice.Ai.setKey(store, ""); onChange(false); editing = false
                }
                PillButton("Salvar", Color.White, Color.Black, Modifier.weight(1f)) {
                    if (key.isNotBlank()) com.galvas.hub.voice.Ai.setKey(store, key)
                    store.putString("aiModel", model.trim())
                    onChange(com.galvas.hub.voice.Ai.hasKey(store)); key = ""; editing = false
                }
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String) {
    Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (value.isEmpty()) Text(hint, color = Hub.Faint, fontSize = 13.sp)
        androidx.compose.foundation.text.BasicTextField(
            value, onChange, singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = Hub.Text, fontSize = 14.sp),
            cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth(),
        )
    }
}


@Composable
private fun ShotChip(onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val thumb = remember { com.galvas.hub.system.ScreenTools.lastThumb(ctx) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF1A1630))
            .border(1.dp, Hub.Purple.copy(alpha = 0.5f), RoundedCornerShape(20.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumb != null) {
            androidx.compose.foundation.Image(
                thumb, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(width = 30.dp, height = 52.dp).clip(RoundedCornerShape(7.dp)),
            )
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text("Print anexado", color = Hub.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("Suas perguntas agora usam esse print", color = Hub.Muted, fontSize = 12.sp)
        }
        Icon(
            Icons.Rounded.Close, "Tirar print", tint = Hub.Muted,
            modifier = Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onRemove).padding(6.dp),
        )
    }
}


/** Escolher a foto do rosto e a cor dos rabiscos. */
@Composable
private fun FaceCard(look: Int, onLook: (Int) -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var accentIdx by remember { mutableStateOf(com.galvas.hub.ui.face.FaceAccents.indexOf(com.galvas.hub.ui.face.FaceStore.accent(ctx))) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; msg = "Montando a colagem…"
        scope.launch {
            val err = com.galvas.hub.ui.face.FaceStore.build(ctx, uri)
            busy = false
            msg = err ?: "Rosto pronto!"
            onChanged()
        }
    }
    GlassCard(radius = 26.dp, padding = 16.dp) {
        Label("Visual do assistente", Hub.Text)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF141416)).padding(4.dp)) {
            listOf("Personagem de fogo", "Rosto colagem").forEachIndexed { i, l ->
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(if (look == i) Color.White else Color.Transparent)
                        .clickable { onLook(i) }.padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(l, color = if (look == i) Color.Black else Hub.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        if (look == 0) return@GlassCard
        Spacer(Modifier.height(14.dp))
        Label("Rosto do assistente", Hub.Text)
        Spacer(Modifier.height(4.dp))
        Text("Escolha uma foto de rosto (pode ser sua). O app recorta e monta a colagem sozinho, no próprio celular.",
            color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(if (busy) "Montando…" else "Escolher foto", Color.White, Color.Black, Modifier.weight(1f)) {
                if (!busy) pick.launch(androidx.activity.result.PickVisualMediaRequest(
                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            PillButton("Usar rabisco", Color(0xFF232325), Hub.Text, Modifier.weight(1f)) {
                com.galvas.hub.ui.face.FaceStore.clear(ctx); msg = null; onChanged()
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Rabiscos")
            com.galvas.hub.ui.face.FaceAccents.forEachIndexed { i, c ->
                Box(
                    Modifier.size(if (i == accentIdx) 28.dp else 22.dp).clip(CircleShape).background(c)
                        .border(2.dp, if (i == accentIdx) Color.White else Color.Transparent, CircleShape)
                        .clickable { accentIdx = i; com.galvas.hub.ui.face.FaceStore.setAccent(ctx, i); onChanged() },
                )
            }
        }
        msg?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Hub.Yellow, fontSize = 12.sp) }
    }
}
