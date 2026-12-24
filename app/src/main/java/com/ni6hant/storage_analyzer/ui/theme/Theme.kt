package com.ni6hant.storage_analyzer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.ni6hant.storage_analyzer.core.model.ThemeMode

private val WhiteColors = lightColorScheme(
    primary = Color(0xFF1B5E20),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7F1B0),
    onPrimaryContainer = Color(0xFF002106),
    secondary = Color(0xFF52634F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E8D0),
    onSecondaryContainer = Color(0xFF101F10),
    background = Color.White,
    onBackground = Color(0xFF191C19),
    surface = Color.White,
    onSurface = Color(0xFF191C19),
    surfaceVariant = Color(0xFFDDE5D8),
    onSurfaceVariant = Color(0xFF414940),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8BD88A),
    onPrimary = Color(0xFF00390E),
    primaryContainer = Color(0xFF1B5E20),
    onPrimaryContainer = Color(0xFFB7F1B0),
    secondary = Color(0xFFB6CCB3),
    onSecondary = Color(0xFF223523),
    secondaryContainer = Color(0xFF3A4B3A),
    onSecondaryContainer = Color(0xFFD5E8D0),
    background = Color(0xFF121512),
    onBackground = Color(0xFFE2E3DE),
    surface = Color(0xFF121512),
    onSurface = Color(0xFFE2E3DE),
    surfaceVariant = Color(0xFF414940),
    onSurfaceVariant = Color(0xFFC1C9BD),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

private val BlackColors = darkColorScheme(
    primary = Color(0xFF8BD88A),
    onPrimary = Color(0xFF00390E),
    primaryContainer = Color(0xFF1B5E20),
    onPrimaryContainer = Color(0xFFB7F1B0),
    secondary = Color(0xFFB6CCB3),
    onSecondary = Color(0xFF223523),
    secondaryContainer = Color(0xFF253225),
    onSecondaryContainer = Color(0xFFD5E8D0),
    background = Color.Black,
    onBackground = Color(0xFFE8E8E8),
    surface = Color.Black,
    onSurface = Color(0xFFE8E8E8),
    surfaceVariant = Color(0xFF1E211E),
    onSurfaceVariant = Color(0xFFB8BDB5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
).copy(
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF080808),
    surfaceContainer = Color(0xFF0C0C0C),
    surfaceContainerHigh = Color(0xFF141414),
    surfaceContainerHighest = Color(0xFF1C1C1C),
    surfaceDim = Color.Black,
    surfaceBright = Color(0xFF2A2A2A)
)

@Composable
fun StorageAnalyzerTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    content: @Composable () -> Unit
) {
    val colors = when (themeMode) {
        ThemeMode.WHITE -> WhiteColors
        ThemeMode.DARK -> DarkColors
        ThemeMode.BLACK -> BlackColors
        ThemeMode.AUTO -> if (isSystemInDarkTheme()) DarkColors else WhiteColors
    }
    MaterialTheme(
        colorScheme = colors,
        typography = Typography(),
        content = content
    )
}
