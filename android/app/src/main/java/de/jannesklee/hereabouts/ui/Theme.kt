package de.jannesklee.hereabouts.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Nextcloud blue, as in the web app and the React Native app
private val Blue = Color(0xFF0082C9)

private val LightColors = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    background = Color(0xFFF5F6FA),
    surface = Color(0xFFF5F6FA),
    error = Color(0xFFDC2626),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5AB4E8),
    onPrimary = Color(0xFF00344F),
    error = Color(0xFFF87171),
)

@Composable
fun HereaboutsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
