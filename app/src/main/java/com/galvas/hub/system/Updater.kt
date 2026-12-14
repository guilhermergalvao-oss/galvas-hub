package com.galvas.hub.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.galvas.hub.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Atualização automática, estilo loja:
 * o GitHub monta o app a cada mudança e publica como "Release";
 * aqui o app confere se tem versão nova, baixa e abre o instalador do Android.
 */
object Updater {
    // Repositório onde o app é publicado
    const val OWNER = "guilhermergalvao-oss"
    const val REPO = "galvas-hub"

    data class Release(val code: Int, val name: String, val notes: String, val apkUrl: String)

    var available by mutableStateOf<Release?>(null)
    var checking by mutableStateOf(false)
    var downloading by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var message by mutableStateOf<String?>(null)
    var notConfigured by mutableStateOf(false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val currentCode get() = BuildConfig.VERSION_CODE
    val currentName get() = BuildConfig.VERSION_NAME

    /** Confere se saiu versão nova (rápido e silencioso). */
    fun check(manual: Boolean = false) {
        if (checking) return
        checking = true
        if (manual) message = null
        scope.launch {
            var status = 0 // 0 = sem internet, 404 = repositório ainda não existe
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val con = (URL("https://api.github.com/repos/$OWNER/$REPO/releases/latest").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000; readTimeout = 8000
                        setRequestProperty("Accept", "application/vnd.github+json")
                        setRequestProperty("User-Agent", "GalvasHub")
                    }
                    status = con.responseCode
                    if (status != 200) return@runCatching null
                    val j = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
                    con.disconnect()
                    val code = j.getString("tag_name").removePrefix("v").toIntOrNull() ?: return@runCatching null
                    val assets = j.getJSONArray("assets")
                    val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                        .firstOrNull { it.getString("name").endsWith(".apk") } ?: return@runCatching null
                    Release(code, j.optString("name", "v$code"), j.optString("body", ""), apk.getString("browser_download_url"))
                }.getOrNull()
            }
            checking = false
            available = r?.takeIf { it.code > currentCode }
            notConfigured = status == 404
            if (manual) message = when {
                status == 404 -> "As atualizações automáticas ainda não foram ligadas: falta criar o repositório \"galvas-hub\" no GitHub. " +
                    "No notebook, abra o Claude Code na pasta do projeto e peça: \"liga as atualizações automáticas\"."
                r == null && status == 0 -> "Sem conexão com o GitHub agora. Tente de novo daqui a pouco."
                r == null -> "O GitHub respondeu com erro ($status). Tente de novo mais tarde."
                available == null -> "Você já está na versão mais nova."
                else -> null
            }
        }
    }

    /** Baixa o APK novo e abre a tela de instalação do Android. */
    fun downloadAndInstall(ctx: Context) {
        val rel = available ?: return
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            // primeira vez: o Android pede para permitir instalar apps vindos do Galvas Hub
            message = "Permita \"Instalar apps desconhecidos\" para o Galvas Hub e toque em Atualizar de novo."
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        downloading = true; progress = 0f; message = null
        scope.launch {
            val file = File(ctx.cacheDir, "updates/galvas-hub.apk")
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    file.parentFile?.mkdirs()
                    var url = URL(rel.apkUrl)
                    var con = url.openConnection() as HttpURLConnection
                    con.instanceFollowRedirects = true
                    con.setRequestProperty("User-Agent", "GalvasHub")
                    // o GitHub redireciona para outro endereço de download
                    var hops = 0
                    while (con.responseCode in 301..308 && hops++ < 5) {
                        url = URL(con.getHeaderField("Location"))
                        con.disconnect()
                        con = url.openConnection() as HttpURLConnection
                        con.setRequestProperty("User-Agent", "GalvasHub")
                    }
                    val total = con.contentLengthLong.coerceAtLeast(1)
                    con.inputStream.use { input ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                val p = (done.toFloat() / total).coerceIn(0f, 1f)
                                withContext(Dispatchers.Main) { progress = p }
                            }
                        }
                    }
                    con.disconnect()
                    true
                }.getOrDefault(false)
            }
            downloading = false
            if (!ok) { message = "O download falhou. Tente de novo."; return@launch }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
