package de.jannesklee.hereabouts.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Nextcloud blue, as in the web app and the React Native app
private val Blue = Color(0xFF0082C9)

// Everything Material would otherwise derive from its purple baseline is set
// here, so cards, dialogs, sheets and selected buttons stay neutral grey and
// blue like the React Native app (white cards on a light grey page).
private val LightColors = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF00344F),
    secondary = Color(0xFF4B5563),
    onSecondary = Color.White,
    // Selected durations, the "Map" pill
    secondaryContainer = Color(0xFFE6F3FA),
    onSecondaryContainer = Color(0xFF005A8C),
    tertiary = Color(0xFF4B5563),
    background = Color(0xFFF5F7FA),
    onBackground = Color(0xFF111111),
    surface = Color(0xFFF5F7FA),
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFF3F4F6),
    onSurfaceVariant = Color(0xFF6B7280),
    surfaceTint = Blue,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Color(0xFF9CA3AF),
    outlineVariant = Color(0xFFE5E7EB),
    error = Color(0xFFDC2626),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5AB4E8),
    onPrimary = Color(0xFF00344F),
    primaryContainer = Color(0xFF004A73),
    onPrimaryContainer = Color(0xFFCDE8F8),
    secondary = Color(0xFF9CA3AF),
    onSecondary = Color(0xFF111111),
    secondaryContainer = Color(0xFF0B3A55),
    onSecondaryContainer = Color(0xFFCDE8F8),
    tertiary = Color(0xFF9CA3AF),
    background = Color(0xFF121417),
    onBackground = Color(0xFFE5E7EB),
    surface = Color(0xFF121417),
    onSurface = Color(0xFFE5E7EB),
    surfaceVariant = Color(0xFF2A2F35),
    onSurfaceVariant = Color(0xFF9CA3AF),
    surfaceTint = Color(0xFF5AB4E8),
    surfaceContainerLowest = Color(0xFF0E1013),
    surfaceContainerLow = Color(0xFF1A1D21),
    surfaceContainer = Color(0xFF1E2226),
    surfaceContainerHigh = Color(0xFF23272C),
    surfaceContainerHighest = Color(0xFF23272C),
    outline = Color(0xFF6B7280),
    outlineVariant = Color(0xFF374151),
    error = Color(0xFFF87171),
)

/** The app bar: Nextcloud blue, a deeper blue at night so it doesn't glare. */
val HeaderBlue: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF00476E) else Blue

@Composable
fun HereaboutsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
