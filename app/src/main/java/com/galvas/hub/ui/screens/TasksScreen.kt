package com.galvas.hub.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PT = Locale("pt", "BR")

@Composable
fun TasksScreen(vm: HubViewModel) {
    var notesTab by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenTitle("Organização", if (notesTab) "Notas" else "Tarefas") }

        // As duas pastas
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                FolderCard(
                    title = "Tarefas",
                    sub = "${vm.tasks.count { !it.done }} pendentes",
                    selected = !notesTab,
                    dark = true,
                    colors = listOf(Hub.Pink, Color(0xFF2B4A6B), Hub.Orange),
                    modifier = Modifier.weight(1f),
                ) { notesTab = false }
                FolderCard(
                    title = "Notas",
                    sub = "${vm.notes.size} salvas",
                    selected = notesTab,
                    dark = false,
                    colors = listOf(Hub.Purple, Color(0xFFB0B0B8), Hub.Blue),
                    modifier = Modifier.weight(1f),
                ) { notesTab = true }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            InputBar(
                hint = if (notesTab) "Escreva uma nota…" else "Nova tarefa…",
                onSubmit = { if (notesTab) vm.addNote(it) else vm.addTask(it) },
            )
        }

        if (!notesTab) {
            if (vm.tasks.isEmpty()) item { Empty("Nenhuma tarefa ainda. Escreva acima ou fale com o assistente.") }
            items(vm.tasks, key = { it.id }) { t ->
                val bg by animateColorAsState(if (t.done) Color(0xFF101011) else Color(0xFF18181A), label = "task")
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(bg)
                        .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(22.dp))
                        .clickable { vm.toggleTask(t.id) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape)
                            .background(if (t.done) Hub.Green else Color.Transparent)
                            .border(2.dp, if (t.done) Hub.Green else Hub.Faint, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (t.done) Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        t.text, color = if (t.done) Hub.Faint else Hub.Text, fontSize = 16.sp,
                        textDecoration = if (t.done) TextDecoration.LineThrough else null,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Rounded.Close, "Apagar", tint = Hub.Faint,
                        modifier = Modifier.size(34.dp).clip(CircleShape).clickable { vm.deleteTask(t.id) }.padding(7.dp),
                    )
                }
            }
        } else {
            if (vm.notes.isEmpty()) item { Empty("Nenhuma nota ainda. Diga \"anotar …\" para o assistente.") }
            items(vm.notes, key = { it.id }) { n ->
                GlassCard(radius = 24.dp, padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(
                            Instant.ofEpochMilli(n.created).atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("EEE dd MMM · HH:mm", PT)).replace(".", ""),
                        )
                        Spacer(Modifier.weight(1f))
                        Icon(
                            Icons.Rounded.Close, "Apagar", tint = Hub.Faint,
                            modifier = Modifier.size(30.dp).clip(CircleShape).clickable { vm.deleteNote(n.id) }.padding(6.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(n.text, color = Hub.Text, fontSize = 16.sp, lineHeight = 22.sp)
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    title: String,
    sub: String,
    selected: Boolean,
    dark: Boolean,
    colors: List<Color>,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    GlassFolder(
        title = title, subtitle = sub, light = !dark, selected = selected,
        buttonIcon = if (selected) Icons.Rounded.Check else Icons.Rounded.MoreHoriz,
        onButton = onClick, onClick = onClick,
        modifier = modifier.height(150.dp),
    ) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(colors)))
    }
}

@Composable
fun Empty(text: String) {
    Text(text, color = Hub.Faint, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))
}
