package com.galvas.hub.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.data.Habit
import com.galvas.hub.data.HubViewModel
import com.galvas.hub.ui.components.*
import com.galvas.hub.ui.theme.Hub
import com.galvas.hub.ui.theme.Mono
import java.time.LocalDate

private val DOW = listOf("S", "T", "Q", "Q", "S", "S", "D") // seg..dom

@Composable
fun HabitsScreen(vm: HubViewModel) {
    var colorIdx by rememberSaveable { mutableStateOf(0) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenTitle("Rotina", "Hábitos") }
        item { StreakCard(vm) }
        item { WeekCard(vm) }
        item { ReminderCard(vm) }

        item {
            Column {
                InputBar(hint = "Novo hábito (ex: Treino)", onSubmit = { vm.addHabit(it, Hub.Accents[colorIdx].toArgb().toLong()) })
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("Cor")
                    Hub.Accents.forEachIndexed { i, c ->
                        Box(
                            Modifier.size(if (i == colorIdx) 28.dp else 22.dp).clip(CircleShape).background(c)
                                .border(2.dp, if (i == colorIdx) Color.White else Color.Transparent, CircleShape)
                                .clickable { colorIdx = i },
                        )
                    }
                }
            }
        }

        if (vm.habits.isEmpty()) item { Empty("Crie seu primeiro hábito acima. Depois é só tocar no dia para marcar.") }
        items(vm.habits, key = { it.id }) { h -> HabitCard(vm, h) }
    }
}

@Composable
private fun HabitCard(vm: HubViewModel, h: Habit) {
    val color = Color(h.color.toInt())
    val today = vm.today()
    val streak = h.streak(today)
    GlassCard(radius = 30.dp, glow = if (h.doneOn(today)) color else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(10.dp))
            Text(h.name, color = Hub.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.LocalFireDepartment, null, tint = if (streak > 0) color else Hub.Faint, modifier = Modifier.size(20.dp))
            Text(" $streak", color = Hub.Text, fontFamily = Mono, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.Close, "Apagar", tint = Hub.Faint,
                modifier = Modifier.size(30.dp).clip(CircleShape).clickable { vm.deleteHabit(h.id) }.padding(6.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        // últimos 7 dias, terminando hoje — toque para marcar/desmarcar
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (i in 6 downTo 0) {
                val day = today - i
                val done = h.doneOn(day)
                val dow = LocalDate.ofEpochDay(day).dayOfWeek.value - 1
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape)
                            .background(if (done) color else Color(0xFF232325))
                            .border(if (day == today && !done) 2.dp else 0.dp, if (day == today && !done) color else Color.Transparent, CircleShape)
                            .clickable { vm.toggleHabit(h.id, day) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(DOW[dow], color = if (day == today) Hub.Text else Hub.Muted, fontFamily = Mono, fontSize = 11.sp)
                }
            }
        }
    }
}
