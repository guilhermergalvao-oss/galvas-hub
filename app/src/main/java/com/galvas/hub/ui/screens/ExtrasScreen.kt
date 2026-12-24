package com.galvas.hub.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.galvas.hub.data.Store
import com.galvas.hub.system.ScreenTools
import com.galvas.hub.system.Turbo
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub

/** Extras: barra lateral, volume por app, pausa do jogo e print, sem as permissões que travam o banco. */
@Composable
fun ExtrasScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var on by remember { mutableStateOf(Turbo.on(store)) }
    var overlay by remember { mutableStateOf(Turbo.canOverlay(ctx)) }
    var usage by remember { mutableStateOf(Turbo.hasUsage(ctx)) }
    // voltou das Configurações: confere de novo o que foi liberado
    LifecycleResumeEffect(Unit) {
        on = Turbo.on(store); overlay = Turbo.canOverlay(ctx); usage = Turbo.hasUsage(ctx); Turbo.sync(ctx)
        onPauseOrDispose { }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { SubHeader("Por cima dos outros apps", "Barra e extras", onBack) }
        item {
            GlassCard(radius = 28.dp, glow = if (on && overlay) Hub.Orange else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (on) "Extras ligados" else "Extras desligados", color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("Barra lateral, volume por app, pausa do jogo e resumo ao desbloquear.", color = Hub.Muted, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    GlowToggle(on, { on = it; Turbo.set(ctx, it) })
                }
                if (on) {
                    Spacer(Modifier.height(16.dp))
                    Permission("1", "Aparecer sobre outros apps", "Para a barra lateral", overlay) { Turbo.openOverlaySettings(ctx) }
                    Spacer(Modifier.height(10.dp))
                    Permission("2", "Acesso ao uso", "Para saber qual app está aberto", usage) { Turbo.openUsageSettings(ctx) }
                    if (!overlay || !usage) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Na tela que abrir, ache Galvas Hub e ligue a chave. Se aparecer \"Configuração restrita\": Configurações > Apps > Galvas Hub > três pontinhos no canto > Permitir configurações restritas.",
                            color = Hub.Muted, fontSize = 13.sp,
                        )
                    }
                }
            }
        }
        item { BankCard(store) }
        if (on && overlay) item { EdgeBarCard() }
        item {
            GlassCard(radius = 28.dp) {
                Label("Print da tela", Hub.Text)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Use os botões da barra lateral ou fale \"tira um print\" ou \"analisa minha tela\". O Android sempre pergunta antes: toque em Iniciar. Isso funciona até com os extras desligados.",
                    color = Hub.Muted, fontSize = 13.sp,
                )
                Spacer(Modifier.height(12.dp))
                PillButton("Testar um print", Color(0xFF232325), Hub.Text, Modifier.fillMaxWidth()) { ScreenTools.print(ctx) }
            }
        }
        item {
            Text("O volume por app fica na aba Música. A pausa do jogo fica em Mais > Desafios.", color = Hub.Faint, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
        }
    }
}

@Composable
private fun Permission(n: String, title: String, sub: String, ok: Boolean, open: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (ok) Hub.Green else Color(0xFF2A2A2C)), contentAlignment = Alignment.Center) {
            if (ok) Icon(Icons.Rounded.Check, "Liberado", tint = Color.Black, modifier = Modifier.size(20.dp))
            else Text(n, color = Hub.Text, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Hub.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(if (ok) "Liberado" else sub, color = Hub.Muted, fontSize = 13.sp)
        }
        if (!ok) Box(
            Modifier.clip(CircleShape).background(Color.White).clickable(onClick = open).padding(horizontal = 16.dp, vertical = 10.dp),
        ) { Text("Liberar", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** A barra sai da frente nos apps de banco e nos que você escolher. */
@Composable
private fun BankCard(store: Store) {
    val ctx = LocalContext.current
    var hidden by remember { mutableStateOf(Turbo.hiddenApps(store)) }
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }
    fun save(s: Set<String>) { hidden = s; Turbo.setHiddenApps(store, s) }
    val found = apps.filter { Turbo.isBank(it.pkg, it.label) }

    GlassCard(radius = 28.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AccountBalance, null, tint = Hub.Green, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Label("Banco", Hub.Text)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (found.isEmpty()) "Quando você abre um app de banco, a barra sai da frente sozinha. Se o seu não for reconhecido, adicione aqui."
            else "A barra sai da frente sozinha em: ${found.joinToString(", ") { it.label }}.",
            color = Hub.Text, fontSize = 14.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text("Se o banco reclamar mesmo assim, desligue os extras na chave aí de cima ou no aviso \"Extras do Hub ligados\".", color = Hub.Muted, fontSize = 13.sp)
        hidden.forEach { pkg ->
            val a = apps.firstOrNull { it.pkg == pkg }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(a?.icon)
                Spacer(Modifier.width(12.dp))
                Text(a?.label ?: pkg, color = Hub.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.Close, "Tirar", tint = Hub.Muted, modifier = Modifier.size(40.dp).clip(CircleShape).clickable { save(hidden - pkg) }.padding(10.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        PillButton("Esconder em outro app", Color(0xFF232325), Hub.Text, Modifier.fillMaxWidth()) { picking = true }
    }
    if (picking) AppPicker(apps.filter { it.pkg !in hidden }, onPick = { save(hidden + it.pkg); picking = false }, onClose = { picking = false })
}

/** Card da tela inicial: atalho para ligar e desligar rápido (antes de usar o banco, por exemplo). */
@Composable
fun ExtrasCard(open: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var on by remember { mutableStateOf(Turbo.on(store)) }
    var ready by remember { mutableStateOf(Turbo.canOverlay(ctx)) }
    LifecycleResumeEffect(Unit) { on = Turbo.on(store); ready = Turbo.canOverlay(ctx); onPauseOrDispose { } }
    GlassCard(radius = 28.dp, glow = if (on && ready) Hub.Orange else null, onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Bolt, null, tint = if (on) Hub.Orange else Hub.Muted, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Barra e extras", color = Hub.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(if (!on) "Desligados" else if (ready) "Ligados" else "Toque para terminar de ligar", color = Hub.Muted, fontSize = 13.sp)
            }
            GlowToggle(on, { on = it; Turbo.set(ctx, it); if (it && !ready) open() })
        }
    }
}
