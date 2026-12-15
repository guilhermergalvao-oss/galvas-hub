package com.galvas.hub.voice

import com.galvas.hub.data.ChatMsg
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.data.Store
import com.galvas.hub.system.weatherText
import com.galvas.hub.ui.theme.OWNER
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * IA de verdade no assistente, usando o Gemini (Google).
 * A chave é grátis no Google AI Studio (aistudio.google.com/apikey); o plano gratuito tem limite de uso por dia.
 * Os comandos do celular (tarefas, música, alarme…) continuam funcionando sem internet; a IA entra
 * quando o pedido não é um comando conhecido.
 */
object Ai {
    const val DEFAULT_MODEL = "gemini-3.5-flash"
    private const val FALLBACK_MODEL = "gemini-flash-latest"
    const val KEY_URL = "https://aistudio.google.com/apikey"

    fun key(s: Store) = s.getString("aiKey", "").trim()
    fun setKey(s: Store, k: String) = s.putString("aiKey", k.trim())
    fun model(s: Store) = s.getString("aiModel", DEFAULT_MODEL).ifBlank { DEFAULT_MODEL }
    fun hasKey(s: Store) = key(s).isNotBlank()

    private fun context(vm: HubViewModel): String {
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM, HH:mm", Locale("pt", "BR")))
        val pend = vm.tasks.filter { !it.done }.take(8).joinToString("; ") { it.text }.ifBlank { "nenhuma" }
        val today = vm.today()
        val habits = vm.habits.joinToString("; ") { "${it.name} (${if (it.doneOn(today)) "feito hoje" else "pendente"}, sequência ${it.streak(today)})" }
            .ifBlank { "nenhum" }
        val w = vm.weather.value?.let { "${it.city}: ${it.temp}°C, ${weatherText(it.code)}, máx ${it.max}°, mín ${it.min}°, chuva ${it.rainChance}%" } ?: "sem dados"
        val steps = if (vm.steps.available.value) "${vm.steps.steps.intValue} de ${vm.stepGoal}" else "sem sensor"
        return """
            Você é o assistente pessoal do $OWNER dentro do app Galvas Hub, no celular dele.
            Responda sempre em português do Brasil, de forma curta (até 3 frases), direta e simpática,
            porque a resposta pode ser falada em voz alta. Não use markdown, listas, asteriscos nem emojis.
            Se não souber algo atual, diga que não tem certeza em vez de inventar.
            Dados atuais do celular:
            - Agora: $now
            - Tarefas pendentes: $pend
            - Hábitos: $habits
            - Passos hoje: $steps
            - Clima: $w
        """.trimIndent()
    }

    /** Pergunta para a IA. Devolve o texto da resposta ou uma mensagem de erro amigável. */
    suspend fun ask(store: Store, vm: HubViewModel, history: List<ChatMsg>, question: String): String =
        withContext(Dispatchers.IO) {
            val key = key(store)
            if (key.isBlank()) return@withContext "A IA ainda não está ligada. Cole sua chave do Google AI Studio no card da IA."
            val contents = JSONArray()
            history.takeLast(8).forEach { m ->
                contents.put(
                    JSONObject().put("role", if (m.fromMe) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", m.text))),
                )
            }
            contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", question))))
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", context(vm)))))
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("maxOutputTokens", 500).put("temperature", 0.7))
                .toString()

            var result = call(model(store), key, body)
            if (result.code == 404 && model(store) != FALLBACK_MODEL) result = call(FALLBACK_MODEL, key, body)

            when (result.code) {
                200 -> parse(result.body) ?: "Não consegui entender a resposta da IA."
                400, 401, 403 -> "A chave da IA parece inválida. Confira no card da IA."
                404 -> "O modelo da IA não foi encontrado. Troque o nome do modelo no card da IA."
                429 -> "Você chegou no limite grátis da IA por agora. Tente mais tarde."
                -1 -> if (result.body == "sem internet") "Sem internet para falar com a IA."
                      else "Não consegui falar com a IA (${result.body}). Tente de novo."
                else -> "A IA deu erro (${result.code}). Tente de novo."
            }
        }

    /** Analisa um print da tela (imagem JPEG em base64) e responde a pergunta. */
    suspend fun askImage(store: Store, question: String, jpegBase64: String): String = withContext(Dispatchers.IO) {
        val key = key(store)
        if (key.isBlank()) return@withContext "Para analisar a tela, ligue a IA no card da IA do assistente."
        val sys = """
            Você é o assistente pessoal do $OWNER. Você recebe um print da tela do celular dele.
            Analise o que aparece de verdade na imagem: leia textos, mensagens de erro, botões e avisos.
            Se houver um erro ou problema, explique o que significa e diga passo a passo curto como resolver.
            Responda em português do Brasil, em até 6 frases, sem markdown, listas, asteriscos ou emojis.
            Se algo não estiver legível na imagem, diga isso em vez de inventar.
        """.trimIndent()
        val parts = JSONArray()
            .put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", jpegBase64)))
            .put(JSONObject().put("text", question))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 700).put("temperature", 0.4))
            .toString()
        var result = call(model(store), key, body)
        if (result.code == 404 && model(store) != FALLBACK_MODEL) result = call(FALLBACK_MODEL, key, body)
        when (result.code) {
            200 -> parse(result.body) ?: "Não consegui entender a resposta da IA."
            400, 401, 403 -> "A chave da IA parece inválida. Confira no card da IA."
            404 -> "O modelo da IA não foi encontrado. Troque o nome do modelo no card da IA."
            413 -> "O print ficou grande demais para enviar."
            429 -> "Você chegou no limite grátis da IA por agora. Tente mais tarde."
            -1 -> if (result.body == "sem internet") "Sem internet para analisar a tela."
                  else "Não consegui falar com a IA (${result.body}). Tente de novo."
            else -> "A IA deu erro (${result.code}). Tente de novo."
        }
    }

    /**
     * Leitor de documentos: manda as páginas (fotos em JPEG ou um PDF) e a pergunta.
     * [history] = conversa anterior sobre o mesmo documento (pergunta, resposta).
     */
    suspend fun askDoc(store: Store, pages: List<Pair<String, String>>, question: String, history: List<Pair<String, String>>): String =
        withContext(Dispatchers.IO) {
            val key = key(store)
            if (key.isBlank()) return@withContext "Para ler documentos, ligue a IA no card da IA da aba Assistente."
            val sys = """
                Você é o assistente de estudos do $OWNER, aluno de curso técnico em Manutenção de Máquinas Pesadas no SENAI.
                Você recebe páginas de um documento (apostila, manual de máquina, prova, trabalho).
                Leia com atenção o que está de verdade no documento. Responda em português do Brasil, com palavras simples.
                Para resumir, use tópicos curtos começando com "- ". Explique termos técnicos quando aparecerem.
                Se a resposta não estiver no documento, diga isso e só depois complete com o que você sabe, deixando claro.
                Não use asteriscos nem markdown de negrito.
            """.trimIndent()
            val contents = JSONArray()
            val first = JSONArray()
            pages.forEach { (mime, b64) -> first.put(JSONObject().put("inlineData", JSONObject().put("mimeType", mime).put("data", b64))) }
            val firstQ = history.firstOrNull()?.first ?: question
            first.put(JSONObject().put("text", firstQ))
            contents.put(JSONObject().put("role", "user").put("parts", first))
            history.forEachIndexed { i, (q, a) ->
                if (i > 0) contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", q))))
                contents.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", a))))
            }
            if (history.isNotEmpty()) contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", question))))
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("maxOutputTokens", 1500).put("temperature", 0.3))
                .toString()
            var result = call(model(store), key, body)
            if (result.code == 404 && model(store) != FALLBACK_MODEL) result = call(FALLBACK_MODEL, key, body)
            when (result.code) {
                200 -> parse(result.body) ?: "Não consegui entender a resposta da IA."
                400 -> "A IA não conseguiu ler esse arquivo. Tente fotos mais nítidas ou um PDF menor."
                401, 403 -> "A chave da IA parece inválida. Confira no card da IA."
                413 -> "O documento ficou grande demais. Mande menos páginas por vez."
                429 -> "Você chegou no limite grátis da IA por agora. Tente mais tarde."
                -1 -> if (result.body == "sem internet") "Sem internet para ler o documento."
                      else "Não consegui falar com a IA (${result.body}). Tente de novo."
                else -> "A IA deu erro (${result.code}). Tente de novo."
            }
        }

    /**
     * Chamada genérica: [parts] = textos/imagens/PDFs. Devolve (texto, null) ou (null, aviso de erro).
     * Com [json] = true a IA responde só JSON.
     */
    suspend fun generate(store: Store, sys: String, parts: JSONArray, maxTokens: Int = 1200, temp: Double = 0.4, json: Boolean = false): Pair<String?, String?> =
        withContext(Dispatchers.IO) {
            val key = key(store)
            if (key.isBlank()) return@withContext null to "Ligue a IA no card da IA da aba Assistente."
            val gen = JSONObject().put("maxOutputTokens", maxTokens).put("temperature", temp)
            if (json) gen.put("responseMimeType", "application/json")
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", gen).toString()
            var r = call(model(store), key, body)
            if (r.code == 404 && model(store) != FALLBACK_MODEL) r = call(FALLBACK_MODEL, key, body)
            when (r.code) {
                200 -> (if (json) parseRaw(r.body) else parse(r.body))?.let { it to null } ?: (null to "Não consegui entender a resposta da IA.")
                400 -> null to "A IA não conseguiu ler esse conteúdo."
                401, 403 -> null to "A chave da IA parece inválida. Confira no card da IA."
                413 -> null to "Ficou grande demais para enviar."
                429 -> null to "Você chegou no limite grátis da IA por agora. Tente mais tarde."
                -1 -> null to (if (r.body == "sem internet") "Sem internet agora." else "Não consegui falar com a IA (${r.body}).")
                else -> null to "A IA deu erro (${r.code}). Tente de novo."
            }
        }

    fun textPart(t: String): JSONObject = JSONObject().put("text", t)
    fun filePart(mime: String, b64: String): JSONObject = JSONObject().put("inlineData", JSONObject().put("mimeType", mime).put("data", b64))

    /** Texto da resposta sem mexer em nada (para JSON). */
    private fun parseRaw(json: String): String? = runCatching {
        val parts = JSONObject(json).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        (0 until parts.length()).map { parts.getJSONObject(it) }.filter { !it.optBoolean("thought") }
            .joinToString("") { it.optString("text") }.trim()
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim().ifBlank { null }
    }.getOrNull()

    private data class Res(val code: Int, val body: String)

    /** Chama a IA; se a conexão falhar, tenta mais uma vez antes de desistir. */
    private fun call(model: String, key: String, body: String): Res {
        val first = callOnce(model, key, body)
        if (first.code != -1) return first
        Thread.sleep(800)
        return callOnce(model, key, body)
    }

    private fun callOnce(model: String, key: String, body: String): Res = try {
        val con = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 90_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", key)
        }
        con.outputStream.use { it.write(body.toByteArray()) }
        val code = con.responseCode
        val text = (if (code in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        con.disconnect()
        Res(code, text)
    } catch (e: Exception) {
        // guarda o motivo para a mensagem de erro ficar clara
        Res(-1, when (e) {
            is java.net.SocketTimeoutException -> "demorou demais"
            is java.net.UnknownHostException -> "sem internet"
            is javax.net.ssl.SSLException -> "conexão segura falhou"
            else -> e.javaClass.simpleName
        })
    }

    private fun parse(json: String): String? = try {
        val parts = JSONObject(json).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        (0 until parts.length())
            .mapNotNull { parts.getJSONObject(it).optString("text").takeIf { t -> t.isNotBlank() && !parts.getJSONObject(it).optBoolean("thought") } }
            .joinToString(" ")
            .replace("*", "")
            .trim()
            .ifBlank { null }
    } catch (e: Exception) {
        null
    }
}
