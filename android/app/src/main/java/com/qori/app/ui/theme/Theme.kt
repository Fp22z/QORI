package com.qori.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Claro = lightColorScheme(
    primary = QoriGreen, onPrimary = Color.White,
    primaryContainer = QoriMint, onPrimaryContainer = QoriGreenDark,
    secondary = QoriPurple, onSecondary = Color.White,
    secondaryContainer = QoriLavender, onSecondaryContainer = Color(0xFF35215D),
    tertiary = QoriAmber, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFEBD0), onTertiaryContainer = Color(0xFF5A3500),
    background = QoriBackground, onBackground = QoriInk,
    surface = Color.White, onSurface = QoriInk, surfaceTint = QoriGreen,
    surfaceVariant = Color(0xFFE4EEE9), onSurfaceVariant = QoriMuted,
    surfaceContainerLow = Color(0xFFFAFCFB), surfaceContainer = Color(0xFFEAF2EE),
    surfaceContainerHigh = Color(0xFFE5EFE9), surfaceContainerHighest = Color(0xFFDFEBE5),
    outline = Color(0xFF6D8479), outlineVariant = QoriBorder,
    error = Color(0xFFA22D3C), errorContainer = Color(0xFFFFE0E4),
    onErrorContainer = Color(0xFF78192A)
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFF86DDBE), onPrimary = QoriGreenDark,
    primaryContainer = QoriGreenDark, onPrimaryContainer = QoriMint,
    secondary = Color(0xFFD5BCFF), onSecondary = Color(0xFF37215E),
    secondaryContainer = Color(0xFF473173), onSecondaryContainer = QoriLavender,
    tertiary = Color(0xFFFFC777), onTertiary = Color(0xFF462B00),
    tertiaryContainer = Color(0xFF5B3A08), onTertiaryContainer = Color(0xFFFFEBD0),
    background = Color(0xFF101B17), onBackground = Color(0xFFE0EFE7),
    surface = Color(0xFF182722), onSurface = Color(0xFFE0EFE7),
    surfaceVariant = Color(0xFF2A3B34), onSurfaceVariant = Color(0xFFBACDC3),
    surfaceContainerLow = Color(0xFF1B2B24), surfaceContainer = Color(0xFF203129),
    surfaceContainerHigh = Color(0xFF263830), surfaceContainerHighest = Color(0xFF31463C),
    outline = Color(0xFF91A59A), outlineVariant = Color(0xFF42594E),
    surfaceTint = Color(0xFF86DDBE)
)

private val FormasQori = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ProyectoQoriTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) Oscuro else Claro,
        typography = Typography,
        shapes = FormasQori
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }
}
