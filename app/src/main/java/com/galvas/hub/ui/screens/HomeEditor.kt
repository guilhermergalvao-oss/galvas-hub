package com.galvas.hub.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.galvas.hub.data.HomeLayout
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub

private class CardInfo(val name: String, val icon: ImageVector, val color: Color)

private val INFO = mapOf(
    "clima" to CardInfo("Clima", Icons.Rounded.WbSunny, Hub.Orange),
    "medidores" to CardInfo("Bateria e anéis", Icons.Rounded.DonutLarge, Hub.Yellow),
    "sequencia" to CardInfo("Sequência e passos", Icons.Rounded.LocalFireDepartment, Hub.Pink),
    "musica" to CardInfo("Música", Icons.Rounded.MusicNote, Hub.Green),
    "agenda" to CardInfo("Agenda", Icons.Rounded.CalendarMonth, Hub.Blue),
    "tarefas" to CardInfo("Resumo das tarefas", Icons.Rounded.Checklist, Hub.Green),
    "alarme" to CardInfo("Alarme e timer", Icons.Rounded.Alarm, Hub.Yellow),
    "navegacao" to CardInfo("Navegação", Icons.Rounded.Navigation, Hub.Blue),
    "galeria" to CardInfo("Galeria", Icons.Rounded.PhotoLibrary, Hub.Yellow),
    "extras" to CardInfo("Barra e extras", Icons.Rounded.Bolt, Hub.Orange),
    "notebook" to CardInfo("Notebook", Icons.Rounded.Laptop, Hub.Orange),
    "backup" to CardInfo("Backup dos dados", Icons.Rounded.CloudUpload, Hub.Muted),
    "versao" to CardInfo("Versão do app", Icons.Rounded.SystemUpdate, Hub.Muted),
    "tela" to CardInfo("Tela sempre ligada", Icons.Rounded.LightMode, Hub.Muted),
)

/** Arrumar a tela inicial: segure as barrinhas para mudar a ordem, toque no olho para esconder. */
@Composable
fun HomeEditor(state: State<HomeLayout>, onChange: (HomeLayout) -> Unit, onDone: () -> Unit) {
    val layout = state.value
    val change by rememberUpdatedState(onChange)
    val haptic = LocalHapticFeedback.current
    val row = with(LocalDensity.current) { 66.dp.toPx() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { ScreenTitle("Tela inicial", "Arrumar") }
            Box(
                Modifier.clip(CircleShape).background(Color.White).clickable(onClick = onDone).padding(horizontal = 20.dp, vertical = 12.dp),
            ) { Text("Pronto", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        }
        Text("Arraste pelas barrinhas para mudar a ordem. Toque no olho para esconder.", color = Hub.Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 14.dp))

        layout.order.forEach { id ->
            key(id) {
                val info = INFO.getValue(id)
                val on = id !in layout.hidden
                val held = dragging == id
                val lift by animateDpAsState(if (held) 8.dp else 0.dp, label = "lift")
                Row(
                    Modifier.zIndex(if (held) 1f else 0f).fillMaxWidth().height(66.dp).padding(vertical = 4.dp)
                        .graphicsLayer { translationY = if (dragging == id) dy else 0f; shadowElevation = lift.toPx(); shape = RoundedCornerShape(20.dp); clip = true }
                        .background(if (held) Color(0xFF2A2A2D) else Color(0xFF161618))
                        .border(1.dp, Color(if (held) 0x40FFFFFF else 0x14FFFFFF), RoundedCornerShape(20.dp)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(50.dp, 58.dp).pointerInput(id) {
                            detectDragGestures(
                                onDragStart = { dragging = id; dy = 0f; haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                onDragEnd = { dragging = null }, onDragCancel = { dragging = null },
                            ) { ch, d ->
                                ch.consume(); dy += d.y
                                val now = state.value // sempre a ordem mais nova, mesmo arrastando rápido
                                val i = now.order.indexOf(id)
                                val step = if (dy > row / 2 && i < now.order.lastIndex) 1 else if (dy < -row / 2 && i > 0) -1 else 0
                                if (step != 0) { dy -= step * row; change(now.move(i, i + step)); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.DragHandle, "Mover ${info.name}", tint = Hub.Muted) }
                    Icon(info.icon, null, tint = if (on) info.color else Hub.Faint, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(info.name, color = if (on) Hub.Text else Hub.Faint, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Icon(
                        if (on) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, if (on) "Esconder ${info.name}" else "Mostrar ${info.name}",
                        tint = if (on) Hub.Text else Hub.Faint,
                        modifier = Modifier.size(52.dp).clip(CircleShape).clickable { onChange(layout.toggle(id)) }.padding(14.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        PillButton("Voltar ao padrão", Color(0xFF232325), Hub.Text) { onChange(HomeLayout()) }
    }
}
