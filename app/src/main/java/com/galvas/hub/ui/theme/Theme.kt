package com.galvas.hub.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Seu nome no app — troque aqui se quiser. */
const val OWNER = "Galvão"

object Hub {
    val Bg = Color(0xFF0B0B0C)
    val Card = Color(0xFF121213)
    val CardTop = Color(0xFF1C1C1E)
    val Track = Color(0xFF2A2A2C)
    val Text = Color(0xFFF2F2F2)
    val Muted = Color(0xFFA0A0A6)
    val Faint = Color(0xFF7C7C83)

    val Green = Color(0xFF2EE66B)
    val Orange = Color(0xFFFF6A1A)
    val Pink = Color(0xFFFF3B6B)
    val Purple = Color(0xFF7B5CFF)
    val Yellow = Color(0xFFF5D90A)
    val Blue = Color(0xFF3B9BFF)

    val Accents = listOf(Orange, Green, Pink, Purple, Yellow, Blue)
}

val Mono = FontFamily.Monospace

@Composable
fun HubTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Hub.Bg,
            surface = Hub.Card,
            primary = Hub.Green,
            onBackground = Hub.Text,
            onSurface = Hub.Text,
        ),
        typography = Typography(),
    ) {
        // letras sem espaço sobrando e linhas proporcionais ao tamanho do texto (vale para o app todo)
        ProvideTextStyle(LocalTextStyle.current.copy(letterSpacing = 0.sp, lineHeight = 1.3.em), content)
    }
}
