package com.galvas.hub.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.system.Agenda
import com.galvas.hub.system.Alarms
import com.galvas.hub.system.DeviceActions
import com.galvas.hub.system.fmtDist
import com.galvas.hub.system.weatherText
import java.time.Instant
import java.time.ZoneId
import com.galvas.hub.system.MediaHub
import com.galvas.hub.system.norm
import com.galvas.hub.system.readBattery
import com.galvas.hub.ui.theme.OWNER
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PT = Locale("pt", "BR")

/** Microfone (fala -> texto) e voz (texto -> fala), tudo grátis e nativo do Android. */
class VoiceController(private val ctx: Context) : RecognitionListener, TextToSpeech.OnInitListener {

    var onFinal: (String) -> Unit = {}
    var onFail: (String) -> Unit = {}

    var listening by mutableStateOf(false)
    var partial by mutableStateOf("")
    var level by mutableFloatStateOf(0f)
    /** Falando (para a boca do rosto mexer). */
    var speaking by mutableStateOf(false)
    var wordTick by mutableStateOf(0)
    var onSpeakDone: () -> Unit = {}

    private var recognizer: SpeechRecognizer? = null
    private val tts = TextToSpeech(ctx.applicationContext, this)

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts.language = PT
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { main.post { speaking = true; wordTick++ } }
            override fun onDone(utteranceId: String?) { main.post { speaking = false; onSpeakDone() } }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { main.post { speaking = false } }
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) { main.post { wordTick++ } }
        })
    }

    private var useOnDevice = false
    private var netRetries = 0

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            onFail("O reconhecimento de voz não está disponível neste celular. Instale/atualize o app Google.")
            return
        }
        if (recognizer == null) {
            // depois de um erro de rede, usa o reconhecimento que roda no próprio celular (sem internet)
            recognizer = (if (useOnDevice && android.os.Build.VERSION.SDK_INT >= 33 &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            else SpeechRecognizer.createSpeechRecognizer(ctx)).also { it.setRecognitionListener(this) }
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, useOnDevice)
        tts.stop()
        partial = ""
        listening = true
        recognizer?.startListening(intent)
    }

    fun stop() {
        recognizer?.stopListening()
        listening = false
    }

    fun speak(text: String) {
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hub")
    }

    fun release() {
        recognizer?.destroy()
        recognizer = null
        tts.stop()
        tts.shutdown()
    }

    override fun onResults(results: Bundle?) {
        netRetries = 0
        listening = false
        level = 0f
        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        partial = ""
        if (!text.isNullOrBlank()) onFinal(text)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            ?.let { if (it.isNotBlank()) partial = it }
    }

    override fun onRmsChanged(rmsdB: Float) {
        level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
    }

    override fun onError(error: Int) {
        listening = false
        level = 0f
        partial = ""
        // erro de rede no reconhecimento: tenta de novo sozinho usando o reconhecimento do próprio celular
        if ((error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                error == SpeechRecognizer.ERROR_SERVER) && netRetries < 1) {
            netRetries++
            useOnDevice = true
            recognizer?.destroy(); recognizer = null
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ start() }, 300)
            return
        }
        val msg = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Não entendi. Toque no microfone e tente de novo."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Preciso da permissão do microfone."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                "O reconhecimento de voz do celular não respondeu. Abra o app Google uma vez e confira se o pacote de português (Brasil) está baixado."
            else -> "Erro no microfone ($error). Tente de novo."
        }
        onFail(msg)
    }

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { level = 0f }
    override fun onEvent(eventType: Int, params: Bundle?) {}
}

/** Entende os comandos em português e executa no celular. */
class CommandEngine(private val ctx: Context, private val vm: HubViewModel) {

    companion object {
        /** Resposta quando não é um comando conhecido (aí a IA pode responder, se estiver ligada). */
        const val UNKNOWN = "Ainda não sei fazer isso. Diga \"ajuda\" para ver o que eu sei, ou ligue a IA no card do assistente."
    }

    val help = listOf(
        "adicionar tarefa estudar hidráulica",
        "anotar trocar óleo na sexta",
        "quais são minhas tarefas",
        "marcar hábito treino",
        "pausar / tocar / próxima música",
        "aumentar o volume",
        "ligar a lanterna",
        "abrir WhatsApp",
        "que horas são",
        "como está a bateria",
        "quantos passos eu dei",
        "como está o clima",
        "o que eu tenho na agenda hoje",
        "alarme às 6 e 30",
        "timer de 10 minutos",
        "me leva para o SENAI",
        "analisa minha tela",
        "tira um print",
        "modo foco",
        "modo silencioso",
    )

    fun handle(raw: String): String {
        val t = norm(raw)
        val src = if (raw.trim().length == t.length) raw.trim() else t

        fun rest(from: Int): String =
            src.substring(from.coerceIn(0, src.length)).trim().trimStart(':', ',', '-', '.').trim()
                .removePrefix("de ").removePrefix("que ").trim()
                .replaceFirstChar { it.titlecase(PT) }

        fun has(vararg words: String) = words.any { t.contains(it) }

        // ---- Tédio: chama um bichinho ----
        if (has("tedio", "entediado", "chama um bicho", "chama um bichinho")) return com.galvas.hub.system.Pets.spawn(ctx)

        // ---- Diário de voz e Modo prova ----
        if (has("diario de voz", "meu diario", "abrir diario", "abre o diario")) {
            runCatching { ctx.startActivity(com.galvas.hub.system.Launch.tab(ctx, 24)) }; return "Abrindo o diário de voz."
        }
        if (has("modo prova", "treinar pra prova", "treinar para a prova")) {
            runCatching { ctx.startActivity(com.galvas.hub.system.Launch.tab(ctx, 23)) }; return "Abrindo o Modo prova."
        }

        // ---- Gastos ----
        if (has("quanto gastei", "quanto eu gastei", "meus gastos", "total de gastos")) {
            val list = com.galvas.hub.system.Expenses.load(ctx)
            val month = java.time.LocalDate.now().withDayOfMonth(1)
            val tot = com.galvas.hub.system.Expenses.monthTotal(list, month)
            val top = list.filter { com.galvas.hub.system.Expenses.monthOf(it) == month }.groupBy { it.cat }
                .mapValues { e -> e.value.sumOf { it.amount } }.maxByOrNull { it.value }
            return if (tot == 0.0) "Você ainda não anotou gastos este mês."
            else "Este mês você gastou ${"%.2f".format(PT, tot)} reais" + (top?.let { ", a maior parte com ${it.key.lowercase(PT)}" } ?: "") + "."
        }
        if (has("gastei", "paguei", "comprei", "gasto de") && Regex("\\d").containsMatchIn(t)) {
            val p = com.galvas.hub.system.Expenses.parse(src) ?: return "Não entendi o valor. Fale tipo: gastei 15 reais no lanche."
            val e = com.galvas.hub.system.Expenses.add(ctx, p.first, p.second)
            return "Anotado: ${"%.2f".format(PT, e.amount)} reais em ${e.desc.lowercase(PT)}, na categoria ${e.cat}."
        }

        // ---- Modo foco ----
        if (has("modo foco", "modo estudo", "hora de estudar", "vou estudar", "foco de") && !has("para", "parar", "desliga", "cancela")) {
            val min = Regex("(\\d+)\\s*min").find(t)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(5, 180) ?: 25
            val silenced = com.galvas.hub.system.Focus.start(ctx, min)
            return "Foco de $min minutos começou. " + if (silenced) "Silenciei o celular. Bons estudos!" else "Bons estudos! Para silenciar sozinho, libere o Não perturbe para o Galvas Hub."
        }
        if (has("foco", "estudo") && has("para", "parar", "desliga", "cancela", "termina")) {
            if (!com.galvas.hub.system.Focus.isActive(ctx)) return "O modo foco não está ligado."
            com.galvas.hub.system.Focus.cancel(ctx)
            return "Parei o foco. O som voltou."
        }

        // ---- Resumo do dia ----
        if (has("resumo do dia", "resumo de hoje", "como esta meu dia", "como vai ser meu dia", "me da um resumo")) {
            return com.galvas.hub.system.Briefing.text(ctx, vm)
        }

        // ---- Tarefas ----
        if (has("tarefa") && has("quais", "minhas tarefas", "lista", "ler", "falta")) {
            val pend = vm.tasks.filter { !it.done }
            return if (pend.isEmpty()) "Você não tem tarefas pendentes."
            else "Você tem ${pend.size} pendente${if (pend.size > 1) "s" else ""}: " +
                pend.take(5).joinToString("; ") { it.text } + "."
        }
        if (has("tarefa") && has("adiciona", "adicione", "cria", "crie", "nova", "novo", "coloca", "coloque", "bota", "lembrar")) {
            val text = rest(t.indexOf("tarefa") + "tarefa".length)
            if (text.isBlank()) return "Qual é a tarefa? Diga, por exemplo: adicionar tarefa estudar."
            vm.addTask(text)
            return "Tarefa adicionada: $text."
        }

        // ---- Notas ----
        Regex("^(anotar|anote|anota|nova nota|criar nota|cria uma nota|criar uma nota|cria nota|nota)\\b").find(t)?.let {
            val text = rest(it.range.last + 1)
            if (text.isBlank()) return "O que eu devo anotar?"
            vm.addNote(text)
            return "Anotado: $text."
        }

        // ---- Timer ---- (antes do clima, porque "temporizador" contém "tempo")
        if (has("timer", "temporizador", "cronometro")) {
            val n = Regex("(\\d+)").find(t)?.value?.toIntOrNull()
                ?: return "De quanto tempo? Diga, por exemplo: timer de 10 minutos."
            val secs = when {
                has("segundo") -> n
                has("hora") -> n * 3600
                else -> n * 60
            }
            val label = when {
                has("segundo") -> "$n segundos"
                has("hora") -> "$n hora${if (n > 1) "s" else ""}"
                else -> "$n minuto${if (n > 1) "s" else ""}"
            }
            return if (Alarms.setTimer(ctx, secs, "Timer $label")) "Timer de $label iniciado." else "Não achei o app Relógio."
        }

        // ---- Alarme ----
        if (has("alarme", "despertador", "me acorda", "me acordar", "desperta")) {
            if (has("qual", "proximo", "tem alarme")) {
                val nx = Alarms.next(ctx) ?: return "Você não tem nenhum alarme ligado."
                val z = Instant.ofEpochMilli(nx).atZone(ZoneId.systemDefault())
                return "Seu próximo alarme é às " + z.format(DateTimeFormatter.ofPattern("HH:mm")) + "."
            }
            val m = Regex("(\\d{1,2})(?:\\s*(?::|h|horas?)\\s*(?:e\\s*)?(\\d{1,2})?)?(?:\\s+e\\s+(\\d{1,2}|meia))?").find(t)
                ?: return "Para que horas? Diga, por exemplo: alarme às 6 e 30."
            var h = m.groupValues[1].toInt()
            val minTxt = m.groupValues[2].ifBlank { m.groupValues[3] }
            val min = when (minTxt) { "" -> 0; "meia" -> 30; else -> minTxt.toInt() }
            if (has("da tarde", "da noite") && h < 12) h += 12
            if (h !in 0..23 || min !in 0..59) return "Esse horário não existe."
            return if (Alarms.setAlarm(ctx, h, min)) "Alarme criado para %02d:%02d.".format(h, min) else "Não achei o app Relógio."
        }

        // ---- Clima ----
        if (has("clima", "tempo", "temperatura", "chover", "chuva", "calor", "frio")) {
            val w = vm.weather.value
            if (w == null) {
                vm.refreshWeather(force = true)
                return "Estou buscando a previsão. Pergunte de novo em alguns segundos."
            }
            return "Em ${w.city}: ${w.temp} graus, ${weatherText(w.code).lowercase()}. " +
                "Máxima de ${w.max}, mínima de ${w.min}, e ${w.rainChance}% de chance de chuva hoje."
        }

        // ---- Agenda ----
        if (has("agenda", "compromisso", "o que eu tenho", "o que tenho")) {
            if (has("adiciona", "marca", "cria", "coloca", "novo", "nova")) {
                val i = listOf("compromisso", "agenda").filter { t.contains(it) }.maxOfOrNull { t.indexOf(it) + it.length } ?: 0
                val title = rest(i).removePrefix("na ").removePrefix("o ").trim().replaceFirstChar { it.titlecase(PT) }
                return if (Agenda.add(ctx, title)) "Abrindo o calendário para você confirmar." else "Não achei um app de calendário."
            }
            if (!Agenda.hasPermission(ctx)) return "Preciso da permissão do calendário. Libere no card Agenda da tela inicial."
            vm.refreshAgenda()
            val todayOnly = has("hoje")
            val list = vm.events.filter {
                !todayOnly || Instant.ofEpochMilli(it.begin).atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
            }
            if (list.isEmpty()) return if (todayOnly) "Você não tem nada marcado hoje." else "Nada marcado nos próximos 7 dias."
            return "Você tem: " + list.take(4).joinToString("; ") { e ->
                val z = Instant.ofEpochMilli(e.begin).atZone(ZoneId.systemDefault())
                val day = when (z.toLocalDate()) {
                    LocalDate.now() -> "hoje"
                    LocalDate.now().plusDays(1) -> "amanhã"
                    else -> z.format(DateTimeFormatter.ofPattern("EEEE", PT))
                }
                "${e.title}, $day" + if (e.allDay) "" else " às " + z.format(DateTimeFormatter.ofPattern("HH:mm"))
            } + "."
        }

        // ---- Hábitos ----
        if (has("habito") && has("marca", "marcar", "fiz", "feito", "conclui", "completei")) {
            val h = vm.habits.firstOrNull { t.contains(norm(it.name)) }
                ?: return if (vm.habits.isEmpty()) "Você ainda não criou hábitos. Crie na aba Hábitos."
                else "Qual hábito? Você tem: " + vm.habits.joinToString(", ") { it.name } + "."
            if (!h.doneOn(vm.today())) vm.toggleHabit(h.id)
            val s = vm.habits.first { it.id == h.id }.streak(vm.today())
            return "${h.name} marcado hoje. Sequência de $s dia${if (s != 1) "s" else ""}!"
        }

        // ---- Prints e análise de tela ----
        val wantsPrint = has("tira um print", "tirar print", "tira print", "tire um print", "captura de tela", "printa")
        val wantsAnalyze = has("analisa", "analise", "analisar", "olha minha tela", "olha a tela", "o que tem na tela",
            "le a tela", "leia a tela", "ve minha tela", "veja minha tela") ||
            (has("tela") && has("erro", "explica", "o que e", "o que significa", "ajuda", "nao entendi"))
        if (wantsPrint || (wantsAnalyze && has("tela", "print", "erro", "isso"))) {
            if (wantsAnalyze && !wantsPrint && !com.galvas.hub.voice.Ai.hasKey(com.galvas.hub.data.Store(ctx))) {
                return "Para analisar a tela, ligue a IA no card da IA, aqui no assistente."
            }
            if (!com.galvas.hub.system.ScreenTools.supported()) return "Prints precisam do Android 11 ou mais novo."
            if (!com.galvas.hub.system.ScreenTools.ready(ctx)) {
                return "Para mexer na tela, ative o Galvas Hub em Acessibilidade. O botão fica no card Barra lateral da tela inicial."
            }
            // sai do app para o print pegar a tela de antes
            (ctx as? android.app.Activity)?.moveTaskToBack(true)
            return if (wantsAnalyze && !wantsPrint) {
                // a pergunta é o que você falou depois de "tela", se tiver
                val idx = listOf("tela", "print").filter { t.contains(it) }.maxOfOrNull { t.indexOf(it) + it.length } ?: t.length
                val q = rest(idx).ifBlank { null }
                com.galvas.hub.system.ScreenTools.analyze(q?.let { "$it (pergunta do usuário sobre esta tela)" }, 1200)
                "Analisando a tela."
            } else {
                com.galvas.hub.system.ScreenTools.print(1200)
                "Tirando o print."
            }
        }

        // ---- Navegação ----
        Regex("^(me leva|me leve|navegar|navega|ir|como chego|como eu chego|rota)\\b.*?\\b(para|pra|ate|ao|a|em|no|na)\\s+(.+)$").find(t)?.let {
            val place = it.groupValues[3].trim().replace(Regex("^(o|a|os|as)\\s+"), "")
            if (place.isBlank()) return "Para onde você quer ir?"
            if (!vm.nav.hasPermission()) { vm.requestedTab.value = 6; return "Preciso da sua localização. Abri a navegação para você permitir." }
            vm.nav.go(place)
            vm.requestedTab.value = 6
            return "Procurando a rota para $place."
        }
        if (has("parar navegacao", "encerrar navegacao", "cancela a rota", "parar a rota")) {
            vm.nav.stop(); return "Navegação encerrada."
        }
        if (has("quanto falta", "que horas eu chego", "falta muito")) {
            val st = vm.nav.status ?: return "Você não está navegando agora."
            val min = Math.round(st.remainingS / 60)
            return "Faltam ${fmtDist(st.remainingM).let { "${it.first} ${if (it.second == "km") "quilômetros" else "metros"}" }}, uns $min minutos."
        }

        // ---- Modos rápidos ----
        if (has("modo", "nao perturbe", "silencia", "silencioso", "vibrar", "vibra")) {
            val m = when {
                has("foco", "trabalho", "nao perturbe", "estudo") -> com.galvas.hub.system.Modes.FOCUS
                has("silencio", "silencia") -> com.galvas.hub.system.Modes.SILENT
                has("vibra") -> com.galvas.hub.system.Modes.VIBRATE
                has("normal", "som", "tira", "desativa", "desliga") -> com.galvas.hub.system.Modes.NORMAL
                else -> -1
            }
            if (m >= 0) {
                val name = com.galvas.hub.system.Modes.names[m]
                return if (com.galvas.hub.system.Modes.set(ctx, m)) "Modo $name ativado."
                else "Preciso da permissão de Não perturbe. Abra a barra lateral, nos modos, e toque em Permitir."
            }
        }

        // ---- Lanterna ---- (desliga antes de liga, porque "desliga" contém "liga")
        if (has("lanterna")) {
            return when {
                has("desliga", "apaga") -> if (DeviceActions.torch(ctx, false)) "Lanterna desligada." else "Não consegui usar a lanterna."
                else -> if (DeviceActions.torch(ctx, true)) "Lanterna ligada." else "Não consegui usar a lanterna."
            }
        }

        // ---- Volume ----
        if (has("volume")) {
            Regex("(\\d{1,3})").find(t)?.let {
                val pct = it.value.toInt().coerceIn(0, 100)
                val am = ctx.getSystemService(android.media.AudioManager::class.java)!!
                val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                MediaHub.setVolume(ctx, Math.round(max * pct / 100f))
                return "Volume em $pct%."
            }
            if (has("aumenta", "sobe", "mais alto")) { MediaHub.adjustVolume(ctx, true); return "Aumentei o volume." }
            if (has("abaixa", "diminui", "baixa", "mais baixo")) { MediaHub.adjustVolume(ctx, false); return "Abaixei o volume." }
        }

        // ---- Música ----
        if (has("proxima", "pula", "avanca", "passa a musica")) { MediaHub.next(ctx); return "Próxima música." }
        if (has("anterior", "volta a musica", "musica de antes")) { MediaHub.previous(ctx); return "Voltando a música." }
        if (has("pausa", "pause", "para a musica", "parar a musica", "parar musica")) { MediaHub.pause(ctx); return "Música pausada." }
        if (has("toca", "tocar", "continua", "despausa", "play", "solta o som")) { MediaHub.play(ctx); return "Tocando." }

        // ---- Abrir apps ----
        Regex("^(abre|abrir|abra|abri|inicia|iniciar)\\s+(o |a )?").find(t)?.let {
            val name = t.substring(it.range.last + 1).trim()
            val opened = DeviceActions.openApp(ctx, name)
            return if (opened != null) "Abrindo $opened." else "Não achei nenhum app chamado \"$name\"."
        }

        // ---- Hora, data ----
        if (has("que horas", "horas sao", "hora agora")) {
            return "Agora são " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + "."
        }
        if (has("que dia", "data de hoje", "dia e hoje", "dia hoje")) {
            return "Hoje é " + LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PT)) + "."
        }

        // ---- Bateria, passos ----
        if (has("bateria")) {
            val b = readBattery(ctx)
            return "Bateria em ${b.level}%" + (if (b.charging) ", carregando" else "") +
                ", temperatura de ${"%.0f".format(b.tempC)} graus."
        }
        if (has("passo")) {
            if (!vm.steps.available.value) return "Este celular não tem sensor de passos."
            val s = vm.steps.steps.intValue
            return "Você deu $s passos hoje. Faltam ${(vm.stepGoal - s).coerceAtLeast(0)} para a meta."
        }

        // ---- Conversa ----
        if (has("ajuda", "o que voce faz", "o que voce sabe", "comandos")) {
            return "Posso: " + help.joinToString("; ") + "."
        }
        if (Regex("^(oi|ola|e ai|bom dia|boa tarde|boa noite)\\b").containsMatchIn(t)) {
            return "Olá, $OWNER! Como posso te ajudar?"
        }
        if (has("obrigad", "valeu")) return "Tamo junto, $OWNER."

        return UNKNOWN
    }
}
