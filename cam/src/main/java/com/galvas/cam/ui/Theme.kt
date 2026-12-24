package com.galvas.cam.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galvas.cam.R

object Cam {
    val Bg = Color(0xFF0C0B0B)
    val Panel = Color(0xFF191716)
    val Line = Color(0xFF2E2A28)
    val Text = Color(0xFFF4F0EA)
    val Muted = Color(0xFFA39C95)
    val Red = Color(0xFFE0182D)
    val Sun = Color(0xFFFFD21F) // o amarelo do foco e do solzinho da câmera
    val Good = Color(0xFF52D681)
    val Glass = Color(0x8C0C0B0B)
}

val Archivo = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
    Font(R.font.archivo_extrabold, FontWeight.ExtraBold),
)

@Composable
fun CamTheme(content: @Composable () -> Unit) {
    val base = Typography()
    fun TextStyle.f() = copy(fontFamily = Archivo)
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Cam.Bg, surface = Cam.Panel, surfaceContainerHigh = Cam.Panel, surfaceContainerLow = Cam.Panel,
            primary = Cam.Red, onPrimary = Color.White, onBackground = Cam.Text, onSurface = Cam.Text, onSurfaceVariant = Cam.Muted,
        ),
        typography = base.copy(
            bodyLarge = base.bodyLarge.f(), bodyMedium = base.bodyMedium.f(), bodySmall = base.bodySmall.f(),
            labelLarge = base.labelLarge.f(), labelMedium = base.labelMedium.f(),
            titleLarge = base.titleLarge.f(), titleMedium = base.titleMedium.f(), headlineSmall = base.headlineSmall.f(),
        ),
    ) {
        CompositionLocalProviderText(content)
    }
}

@Composable
private fun CompositionLocalProviderText(content: @Composable () -> Unit) =
    ProvideTextStyle(TextStyle(fontFamily = Archivo, color = Cam.Text, fontSize = 15.sp), content)

/** Botão redondo só com ícone. [label] é lido em voz alta pelo leitor de tela. */
@Composable
fun RoundButton(
    icon: ImageVector, label: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, on: Boolean = false, size: Dp = 48.dp, bg: Color = Cam.Glass, enabled: Boolean = true,
) {
    Box(
        modifier.size(size).clip(CircleShape).background(if (on) Cam.Sun else bg)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = (if (on) Color.Black else Cam.Text).copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(size * 0.48f))
    }
}

/** Botão comprido com texto. */
@Composable
fun Pill(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    icon: ImageVector? = null, filled: Boolean = false, on: Boolean = false, enabled: Boolean = true,
) {
    val bg = when { on -> Cam.Text; filled -> Cam.Red; else -> Cam.Panel }
    val fg = (if (on) Color.Black else Color.White).copy(alpha = if (enabled) 1f else 0.4f)
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(bg.copy(alpha = if (enabled) bg.alpha else bg.alpha * 0.5f))
            .then(if (!filled && !on) Modifier.border(1.dp, Cam.Line, RoundedCornerShape(24.dp)) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RoundButton(CamIcons.Back, "Voltar", onBack, bg = Color.Transparent)
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), maxLines = 1)
        actions()
    }
}
