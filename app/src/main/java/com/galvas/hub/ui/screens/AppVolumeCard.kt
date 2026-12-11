package com.galvas.hub.ui.screens

import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import com.galvas.hub.data.Store
import com.galvas.hub.system.AppVolume
import com.galvas.hub.system.norm
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class AppItem(val pkg: String, val label: String, val icon: ImageBitmap?)

suspend fun loadApps(ctx: android.content.Context): List<AppItem> = withContext(Dispatchers.IO) {
    val pm = ctx.packageManager
    pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .distinctBy { it.activityInfo.packageName }
        .map {
            val icon = runCatching { it.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString(), icon)
        }
        .sortedBy { norm(it.label) }
}

@Composable
fun AppVolumeCard() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val volumes = remember { mutableStateMapOf<String, Int>().apply { putAll(AppVolume.load(store)) } }
    var serviceOn by remember { mutableStateOf(AppVolume.isServiceOn(ctx)) }
    var enabled by remember { mutableStateOf(store.getBool("avOn", true)) }
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    var indep by remember { mutableStateOf(AppVolume.independent(store)) }

    LaunchedEffect(Unit) { apps = loadApps(ctx) }
    // Atualiza sozinho: o serviço aprende os volumes enquanto você usa os apps
    LaunchedEffect(Unit) {
        while (true) {
            serviceOn = AppVolume.isServiceOn(ctx)
            indep = AppVolume.independent(store)
            val fresh = AppVolume.load(store)
            if (fresh != volumes.toMap()) { volumes.clear(); volumes.putAll(fresh) }
            delay(1500)
        }
    }

    fun persist() = AppVolume.save(store, volumes.toMap())

    GlassCard(radius = 32.dp, glow = if (serviceOn && enabled) Hub.Green else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Volume por app", Hub.Text)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (!serviceOn) "Precisa ser ativado na Acessibilidade" else if (enabled) "Ativo · aprende quando você ajusta" else "Pausado",
                    color = Hub.Muted, fontSize = 12.sp,
                )
            }
            if (serviceOn) GlowToggle(enabled, { enabled = it; store.putBool("avOn", it) }, Hub.Green)
        }

        if (!serviceOn) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Abra Acessibilidade > Apps instalados > \"Galvas Hub — Volume por app\" e ligue. " +
                    "Ele só percebe qual app está aberto; não lê nada da tela.",
                color = Hub.Text, fontSize = 14.sp, lineHeight = 20.sp,
            )
            Spacer(Modifier.height(12.dp))
            PillButton("Abrir Acessibilidade", Hub.Green, Color.Black) { AppVolume.openSettings(ctx) }
        }

        Spacer(Modifier.height(14.dp))
        if (volumes.isEmpty()) {
            Text("Nenhum app ainda. Adicione o Instagram, o Spotify…", color = Hub.Faint, fontSize = 14.sp)
        } else {
            Text(
                "Apps com ♪ mantêm o próprio volume mesmo tocando no fundo. Os outros mudam o volume quando aparecem na tela.",
                color = Hub.Muted, fontSize = 12.sp, lineHeight = 16.sp,
            )
            Spacer(Modifier.height(10.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            volumes.toList().sortedBy { (pkg, _) -> norm(apps.firstOrNull { it.pkg == pkg }?.label ?: pkg) }.forEach { (pkg, pct) ->
                val app = apps.firstOrNull { it.pkg == pkg }
                AppVolumeRow(
                    label = app?.label ?: pkg,
                    icon = app?.icon,
                    pct = pct,
                    independent = pkg in indep,
                    onChange = { volumes[pkg] = it; persist() },
                    onRemove = { volumes.remove(pkg); persist() },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        PillButton("+ Adicionar app", Color(0xFF232325), Hub.Text) { picking = true }
    }

    if (picking) {
        AppPicker(
            apps = apps.filter { it.pkg !in volumes.keys },
            onPick = { volumes[it.pkg] = 50; persist(); picking = false },
            onClose = { picking = false },
        )
    }
}

@Composable
private fun AppVolumeRow(label: String, icon: ImageBitmap?, pct: Int, independent: Boolean, onChange: (Int) -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF18181A)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = Hub.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("$pct%", color = Hub.Muted, fontFamily = Mono, fontSize = 12.sp)
            }
            if (independent) {
                Text("♪ som independente, mesmo no fundo", color = Hub.Green, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            // barra de volume (toque ou arraste)
            Box(
                Modifier.fillMaxWidth().height(22.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { o -> onChange(((o.x / size.width) * 100).toInt().coerceIn(0, 100)) }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { ch, _ ->
                            onChange(((ch.position.x / size.width) * 100).toInt().coerceIn(0, 100))
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0xFF2E2E30)))
                Box(Modifier.fillMaxWidth(pct / 100f).height(6.dp).clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(Hub.Green.copy(alpha = 0.6f), Hub.Green))))
            }
        }
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.Close, "Remover", tint = Hub.Faint,
            modifier = Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onRemove).padding(6.dp))
    }
}

@Composable
fun AppIcon(icon: ImageBitmap?) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF26262A)), contentAlignment = Alignment.Center) {
        if (icon != null) Image(icon, null, Modifier.fillMaxSize())
        else Icon(Icons.Rounded.Apps, null, tint = Hub.Muted)
    }
}

@Composable
fun AppPicker(apps: List<AppItem>, onPick: (AppItem) -> Unit, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.8f).clip(RoundedCornerShape(30.dp))
                .background(Color(0xFF121213)).border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(30.dp))
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Escolha um app", color = Hub.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.Close, "Fechar", tint = Hub.Muted,
                    modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClose).padding(6.dp))
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().clip(CircleShape).background(Color(0xFF1C1C1E)).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (q.isEmpty()) Text("Buscar…", color = Hub.Faint, fontSize = 15.sp)
                BasicTextField(q, { q = it }, singleLine = true, textStyle = TextStyle(color = Hub.Text, fontSize = 15.sp),
                    cursorBrush = SolidColor(Hub.Text), modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(10.dp))
            if (apps.isEmpty()) Text("Carregando apps…", color = Hub.Muted, fontSize = 14.sp)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(apps.filter { q.isBlank() || norm(it.label).contains(norm(q)) }, key = { it.pkg }) { a ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onPick(a) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(a.icon)
                        Spacer(Modifier.width(12.dp))
                        Text(a.label, color = Hub.Text, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}
