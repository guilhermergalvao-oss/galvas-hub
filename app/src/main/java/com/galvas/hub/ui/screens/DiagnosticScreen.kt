package com.galvas.hub.ui.screens

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Um problema encontrado: o que é, por que deixa lento e o que fazer. */
data class Finding(val level: Int, val title: String, val detail: String, val action: String? = null, val intent: (Context) -> Intent? = { null })

data class DiagReport(
    val ramUsedPct: Int, val ramFreeGb: Double, val ramTotalGb: Double, val lowRam: Boolean,
    val diskUsedPct: Int, val diskFreeGb: Double, val diskTotalGb: Double,
    val battTemp: Double, val battPct: Int, val powerSave: Boolean,
    val heavy: List<Pair<String, Long>>, // app, minutos de uso em 24h
    val usageAllowed: Boolean, val appCount: Int,
    val findings: List<Finding>,
)

private fun usageAllowed(ctx: Context): Boolean {
    val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    @Suppress("DEPRECATION")
    return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
}

suspend fun runDiagnostic(ctx: Context): DiagReport = withContext(Dispatchers.Default) {
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    val gb = 1024.0 * 1024 * 1024
    val ramUsed = ((mi.totalMem - mi.availMem) * 100 / mi.totalMem).toInt()

    val st = StatFs(Environment.getDataDirectory().path)
    val total = st.totalBytes.toDouble(); val free = st.availableBytes.toDouble()
    val diskUsed = ((total - free) * 100 / total).toInt()

    val bi = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val temp = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
    val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager

    val allowed = usageAllowed(ctx)
    val pkgm = ctx.packageManager
    val heavy = if (allowed) {
        val us = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        us.queryAndAggregateUsageStats(now - 24 * 3600_000L, now).values
            .filter { it.totalTimeInForeground > 60_000 && it.packageName != ctx.packageName }
            .sortedByDescending { it.totalTimeInForeground }.take(6)
            .map { s -> (runCatching { pkgm.getApplicationLabel(pkgm.getApplicationInfo(s.packageName, 0)).toString() }.getOrDefault(s.packageName)) to s.totalTimeInForeground / 60_000 }
    } else emptyList()
    val appCount = pkgm.getInstalledApplications(0).count { it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0 }

    val f = mutableListOf<Finding>()
    if (diskUsed >= 90) f += Finding(2, "Armazenamento quase cheio ($diskUsed%)",
        "Com menos de 10% livre o Android fica bem mais lento para abrir apps e salvar arquivos. Apague vídeos do WhatsApp, fotos repetidas e apps que não usa.",
        "Abrir armazenamento") { Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) }
    else if (diskUsed >= 80) f += Finding(1, "Armazenamento ficando cheio ($diskUsed%)",
        "Ainda funciona, mas acima de 90% começa a travar. Vale limpar a pasta de mídia do WhatsApp.", "Abrir armazenamento") { Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) }
    if (mi.lowMemory || ramUsed >= 85) f += Finding(2, "Memória RAM no limite ($ramUsed%)",
        "Seu celular tem ${"%.0f".format(mi.totalMem / gb)} GB de RAM. Com muitos apps abertos o sistema fecha e reabre tudo, e isso é o que mais trava. Feche apps pesados (jogos, TikTok, Instagram) que não está usando.",
        "Ver apps abertos") { Intent(Settings.ACTION_APPLICATION_SETTINGS) }
    else if (ramUsed >= 70) f += Finding(1, "RAM bem ocupada ($ramUsed%)", "Normal em celulares com 4 GB, mas evite deixar jogos abertos em segundo plano.")
    if (temp >= 42) f += Finding(2, "Bateria quente (${"%.1f".format(temp)} °C)",
        "Quando esquenta, o processador diminui a velocidade de propósito para se proteger. Tire a capinha, pare de jogar ou carregar ao mesmo tempo.")
    else if (temp >= 38) f += Finding(1, "Bateria morna (${"%.1f".format(temp)} °C)", "Ainda ok, mas se ficar acima de 42 °C o celular fica lento.")
    if (pm.isPowerSaveMode) f += Finding(1, "Economia de energia ligada",
        "Ela deixa o processador mais lento de propósito. Desligue se quiser desempenho.", "Abrir bateria") { Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS) }
    if (appCount > 80) f += Finding(1, "Muitos apps instalados ($appCount)",
        "Cada app pode rodar coisas em segundo plano. Desinstale os que não usa há meses.", "Ver apps") { Intent(Settings.ACTION_APPLICATION_SETTINGS) }
    val anim = runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE) }.getOrDefault(1f)
    if (anim >= 1f) f += Finding(0, "Dica: animações mais rápidas",
        "Nas Opções do desenvolvedor, mude as 3 \"Escala de animação\" para 0,5x. O celular parece bem mais rápido.", "Abrir opções do desenvolvedor") { Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) }
    if (heavy.isNotEmpty() && heavy.first().second > 180) f += Finding(0, "${heavy.first().first} foi o mais usado hoje",
        "Ficou ${heavy.first().second / 60}h${heavy.first().second % 60}min na tela. Apps de vídeo curto gastam muita bateria e esquentam o celular.")
    f += Finding(0, "Reinicie o celular 1 vez por semana", "Limpa a memória e processos travados. Na Samsung dá para agendar em Cuidados com o dispositivo > Otimização automática.",
        "Abrir cuidados do dispositivo") { Intent().setClassName("com.samsung.android.lool", "com.samsung.android.sm.ui.dashboard.SmartManagerDashBoardActivity") }

    DiagReport(ramUsed, mi.availMem / gb, mi.totalMem / gb, mi.lowMemory, diskUsed, free / gb, total / gb, temp, pct, pm.isPowerSaveMode,
        heavy, allowed, appCount, f.sortedByDescending { it.level })
}

@Composable
fun DiagnosticScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf<DiagReport?>(null) }
    var run by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) { run++; onPauseOrDispose { } }
    LaunchedEffect(run) { report = runDiagnostic(ctx) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareButton(Icons.Rounded.ArrowBack, "Voltar") { onBack() }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Label("O que pode estar travando")
                    Text("Diagnóstico", color = Hub.Text, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                }
                SquareButton(Icons.Rounded.Refresh, "Analisar de novo") { report = null; run++ }
            }
        }
        val r = report
        if (r == null) { item { GlassCard { Text("Analisando o celular…", color = Hub.Muted) } }; return@LazyColumn }

        item {
            val bad = r.findings.count { it.level == 2 }; val warn = r.findings.count { it.level == 1 }
            val (c, msg) = when {
                bad > 0 -> Hub.Pink to "Achei $bad coisa${if (bad > 1) "s" else ""} que deixa${if (bad > 1) "m" else ""} o celular lento"
                warn > 0 -> Hub.Orange to "Está ok, mas dá para melhorar"
                else -> Hub.Green to "Tudo certo por aqui"
            }
            GlassCard(radius = 30.dp, padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(10.dp))
                    Text(msg, color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Meter("RAM", r.ramUsedPct, "${"%.1f".format(r.ramFreeGb)} GB livres", Modifier.weight(1f))
                    Meter("Armazenamento", r.diskUsedPct, "${"%.0f".format(r.diskFreeGb)} GB livres", Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Meter("Temperatura", ((r.battTemp - 20) / 25 * 100).toInt().coerceIn(0, 100), "${"%.1f".format(r.battTemp)} °C", Modifier.weight(1f))
                    Meter("Bateria", 100 - r.battPct, "${r.battPct}%" + if (r.powerSave) " · economia" else "", Modifier.weight(1f))
                }
            }
        }
        items(r.findings.size) { i ->
            val f = r.findings[i]
            val (icon, c) = when (f.level) { 2 -> Icons.Rounded.Error to Hub.Pink; 1 -> Icons.Rounded.Warning to Hub.Orange; else -> Icons.Rounded.Lightbulb to Hub.Blue }
            FindingCard(f, icon, c)
        }
        item {
            GlassCard(radius = 26.dp, padding = 16.dp) {
                Label("Apps mais usados (24h)", Hub.Text)
                Spacer(Modifier.height(8.dp))
                if (!r.usageAllowed) {
                    Text("Para ver quais apps você mais usa, libere o \"Acesso ao uso\" para o Galvas Hub.", color = Hub.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    PillButton("Liberar acesso", Color.White, Color.Black) {
                        ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                            data = Uri.parse("package:${ctx.packageName}"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    }
                } else r.heavy.forEach { (name, min) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, color = Hub.Text, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(if (min >= 60) "${min / 60}h${"%02d".format(min % 60)}" else "${min}min", color = Hub.Muted, fontFamily = Mono)
                    }
                }
            }
        }
    }
}

@Composable
private fun Meter(label: String, pct: Int, sub: String, modifier: Modifier) {
    val c = when { pct >= 85 -> Hub.Pink; pct >= 70 -> Hub.Orange; else -> Hub.Green }
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF161618)).padding(12.dp)) {
        Text(label, color = Hub.Muted, fontSize = 11.sp)
        Text("$pct%", color = Hub.Text, fontSize = 22.sp, fontFamily = Mono)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color(0xFF2A2A2C))) {
            Box(Modifier.fillMaxWidth(pct / 100f).fillMaxHeight().clip(CircleShape).background(c))
        }
        Spacer(Modifier.height(6.dp))
        Text(sub, color = Hub.Faint, fontSize = 11.sp)
    }
}

@Composable
private fun FindingCard(f: Finding, icon: ImageVector, c: Color) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF121214)).padding(16.dp)) {
        Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.title, color = Hub.Text, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(f.detail, color = Hub.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            if (f.action != null) {
                Spacer(Modifier.height(8.dp))
                Text(f.action + " →", color = c, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable {
                    val i = f.intent(ctx)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { ctx.startActivity(i) }.onFailure { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
            }
        }
    }
}
