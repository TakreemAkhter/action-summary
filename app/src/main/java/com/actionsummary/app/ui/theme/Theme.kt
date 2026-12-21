package com.actionsummary.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val EmeraldPrimary = Color(0xFF1B5E4B)
private val EmeraldLight = Color(0xFF66C5A5)
private val AmberAccent = Color(0xFFD97706)
private val AmberLight = Color(0xFFFBBF24)

private val LightColors = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4EFE5),
    onPrimaryContainer = Color(0xFF062118),
    secondary = AmberAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF451A03),
    background = Color(0xFFF7F9F8),
    onBackground = Color(0xFF151C19),
    surface = Color.White,
    onSurface = Color(0xFF151C19),
    surfaceVariant = Color(0xFFE7EFEC),
    onSurfaceVariant = Color(0xFF3E4C46),
    error = Color(0xFFB3261E)
)

private val DarkColors = darkColorScheme(
    primary = EmeraldLight,
    onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF134839),
    onPrimaryContainer = Color(0xFFD4EFE5),
    secondary = AmberLight,
    onSecondary = Color(0xFF451A03),
    secondaryContainer = Color(0xFF78350F),
    onSecondaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF0F1513),
    onBackground = Color(0xFFE2EAE6),
    surface = Color(0xFF161E1B),
    onSurface = Color(0xFFE2EAE6),
    surfaceVariant = Color(0xFF23302B),
    onSurfaceVariant = Color(0xFFB9C9C2),
    error = Color(0xFFF2B8B5)
)

@Composable
fun ActionSummaryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
