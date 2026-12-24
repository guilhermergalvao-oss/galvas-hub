package com.galvas.hub.ui.screens

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.Tabs
import com.galvas.hub.ui.components.Label
import com.galvas.hub.ui.components.ScreenTitle
import com.galvas.hub.ui.components.pressScale
import com.galvas.hub.ui.theme.Hub

private data class Tool(val tab: Int, val icon: ImageVector, val title: String, val sub: String, val color: Color)

private val groups = listOf(
    "Celular" to listOf(
        Tool(Tabs.EXTRAS, Icons.Rounded.Bolt, "Barra e extras", "Barra, volume e print", Hub.Orange),
        Tool(Tabs.GALLERY, Icons.Rounded.PhotoLibrary, "Galeria e pastas", "Fotos e arquivos", Hub.Yellow),
        Tool(Tabs.NAV, Icons.Rounded.Navigation, "Navegação", "Rotas sem Google Maps", Hub.Blue),
        Tool(Tabs.DIAG, Icons.Rounded.Speed, "Diagnóstico", "O que está travando", Hub.Yellow),
    ),
    "Estudo e rotina" to listOf(
        Tool(Tabs.FOCUS, Icons.Rounded.Timer, "Modo foco", "Estudar sem distração", Hub.Purple),
        Tool(Tabs.EXAM, Icons.Rounded.School, "Modo prova", "Perguntas todo dia", Hub.Blue),
        Tool(Tabs.DOCS, Icons.Rounded.DocumentScanner, "Documentos", "Foto ou PDF: a IA resume", Hub.Blue),
        Tool(Tabs.DIARY, Icons.Rounded.KeyboardVoice, "Diário de voz", "Fale, a IA resume", Hub.Purple),
        Tool(Tabs.CHALLENGES, Icons.Rounded.EmojiEvents, "Desafios", "Um desafio rápido", Hub.Orange),
        Tool(Tabs.ROUTINE, Icons.Rounded.WbSunny, "Resumo e backup", "Manhã falada e cópia", Hub.Yellow),
    ),
    "Dinheiro" to listOf(
        Tool(Tabs.EXPENSES, Icons.Rounded.ReceiptLong, "Gastos", "Para onde vai o dinheiro", Hub.Green),
        Tool(Tabs.VAULT, Icons.Rounded.Savings, "Cofre", "Metas de dinheiro guardado", Hub.Pink),
        Tool(Tabs.MARKET, Icons.Rounded.ShowChart, "Bolsa e Bitcoin", "Ações, cripto e dólar", Hub.Green),
    ),
    "Criar" to listOf(
        Tool(Tabs.COLLAGE, Icons.Rounded.Collections, "Quadro", "Colagem para imprimir", Hub.Pink),
    ),
)

/** Aba "Mais": todas as outras funções do app, separadas por assunto. */
@Composable
fun MoreScreen(open: (Int) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { ScreenTitle("Ferramentas", "Mais") }
        groups.forEachIndexed { g, (name, tools) ->
            item(span = { GridItemSpan(maxLineSpan) }) { Label(name, Hub.Text, Modifier.padding(top = if (g == 0) 0.dp else 12.dp, start = 4.dp)) }
            items(tools, span = { t -> GridItemSpan(if (t == tools.last() && tools.size % 2 == 1) maxLineSpan else 1) }) { t -> ToolCard(t) { open(t.tab) } }
        }
    }
}

@Composable
private fun ToolCard(t: Tool, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.fillMaxWidth().height(132.dp).pressScale(touch).clip(shape)
            .background(Brush.verticalGradient(listOf(lerp(Color(0xFF151516), t.color, 0.22f), Color(0xFF111112))))
            .border(1.dp, t.color.copy(alpha = 0.3f), shape)
            .clickable(touch, LocalIndication.current, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(t.color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(t.icon, null, tint = t.color, modifier = Modifier.size(23.dp))
        }
        Column {
            Text(t.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.sub, color = Hub.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
