package com.ben.amori.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color.Black,          // Black as primary
    secondary = Color.Gray,         // Secondary accent
    background = Color.White,       // Background remains white
    surface = Color.Transparent,
    onPrimary = Color.White,        // Text/icons on black background will be white
    onSecondary = Color.White,
    onBackground = Color.Black,
    onSurface = Color.Black,
    error = Color(0xFFCF6679)
)

@Composable
fun AmoriTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
