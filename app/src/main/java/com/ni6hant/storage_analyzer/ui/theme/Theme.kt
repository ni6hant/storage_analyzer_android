package com.ni6hant.storage_analyzer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B5E20),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7F1B0),
    onPrimaryContainer = Color(0xFF002106),
    secondary = Color(0xFF52634F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E8D0),
    onSecondaryContainer = Color(0xFF101F10),
    surface = Color(0xFFF8F9FA),
    onSurface = Color(0xFF191C19),
    surfaceVariant = Color(0xFFDDE5D8),
    onSurfaceVariant = Color(0xFF414940),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

@Composable
fun StorageAnalyzerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = Typography(),
        content = content
    )
}
