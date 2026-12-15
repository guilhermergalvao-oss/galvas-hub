package com.galvas.hub.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.hub.Tabs
import com.galvas.hub.ui.components.Label
import com.galvas.hub.ui.theme.Hub

private data class Tool(val tab: Int, val icon: ImageVector, val title: String, val sub: String, val color: Color)

private val tools = listOf(
    Tool(Tabs.CHALLENGES, Icons.Rounded.EmojiEvents, "Desafios", "Em casa? Um desafio rápido", Hub.Orange),
    Tool(Tabs.EXAM, Icons.Rounded.School, "Modo prova", "10 min de perguntas por dia", Hub.Blue),
    Tool(Tabs.DIARY, Icons.Rounded.KeyboardVoice, "Diário de voz", "Fale do seu dia, a IA resume", Hub.Purple),
    Tool(Tabs.COLLAGE, Icons.Rounded.Collections, "Quadro", "Colagem sem fundo para imprimir", Hub.Pink),
    Tool(Tabs.FOCUS, Icons.Rounded.Timer, "Modo foco", "Estudar sem distração", Hub.Purple),
    Tool(Tabs.EXPENSES, Icons.Rounded.ReceiptLong, "Gastos", "Para onde vai o dinheiro", Hub.Green),
    Tool(Tabs.DOCS, Icons.Rounded.DocumentScanner, "Leitor de documentos", "Foto ou PDF: a IA resume", Hub.Blue),
    Tool(Tabs.ROUTINE, Icons.Rounded.WbSunny, "Resumo e backup", "Manhã falada e cópia de tudo", Hub.Yellow),
    Tool(Tabs.MARKET, Icons.Rounded.ShowChart, "Bolsa e Bitcoin", "Ações, cripto e dólar", Hub.Green),
    Tool(Tabs.VAULT, Icons.Rounded.Savings, "Cofre", "Metas de dinheiro guardado", Hub.Pink),
    Tool(Tabs.DIAG, Icons.Rounded.Speed, "Diagnóstico", "O que pode estar travando", Hub.Yellow),
    Tool(Tabs.AUTO, Icons.Rounded.TouchApp, "Auto clique e macros", "Toques automáticos", Hub.Orange),
    Tool(Tabs.GALLERY, Icons.Rounded.PhotoLibrary, "Galeria e pastas", "Fotos e arquivos", Hub.Yellow),
    Tool(Tabs.NAV, Icons.Rounded.Navigation, "Navegação", "Rotas sem Google Maps", Hub.Blue),
)

/** Aba "Mais": todas as outras funções do app. */
@Composable
fun MoreScreen(open: (Int) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 130.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 8.dp, bottom = 6.dp)) {
                Label("Ferramentas")
                Text("Mais", color = Hub.Text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
            }
        }
        items(tools) { t ->
            Column(
                Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(30.dp))
                    .background(Brush.verticalGradient(listOf(lerp(Color(0xFF151516), t.color, 0.22f), Color(0xFF111112))))
                    .border(1.dp, t.color.copy(alpha = 0.3f), RoundedCornerShape(30.dp))
                    .clickable { open(t.tab) }
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(t.color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(t.icon, null, tint = t.color, modifier = Modifier.size(26.dp))
                }
                Column {
                    Text(t.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
                    Text(t.sub, color = Hub.Muted, fontSize = 12.sp, lineHeight = 15.sp)
                }
            }
        }
    }
}
