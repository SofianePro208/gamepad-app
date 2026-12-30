package com.gamepad.hid.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object OledColors {
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF0D0D0D)
    val SurfaceElevated = Color(0xFF161616)
    val Outline = Color(0xFF555555)
    val OutlineSubtle = Color(0xFF2B2B2B)
    val OutlinePressed = Color(0xFFFFFFFF)
    val FillPressed = Color(0xFF1F1F1F)
    val White = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF9A9A9A)
    val StickBaseFill = Color(0xFF050505)
    val StickCapOuter = Color(0xFF1E1E1E)
    val StickCapInner = Color(0xFF2E2E2E)
    val StickTexture = Color(0xFF424242)
    val StatusConnected = Color(0xFF34D399)
    val StatusWaiting = Color(0xFFFBBF24)
    val StatusError = Color(0xFFF87171)
    val StatusIdle = Color(0xFF666666)
}

private val DarkColorScheme = darkColorScheme(
    primary = OledColors.White,
    onPrimary = OledColors.Black,
    secondary = Color(0xFF888888),
    onSecondary = OledColors.Black,
    background = OledColors.Black,
    onBackground = OledColors.White,
    surface = OledColors.Surface,
    onSurface = OledColors.White,
    surfaceVariant = OledColors.SurfaceElevated,
    onSurfaceVariant = OledColors.TextSecondary,
    outline = OledColors.Outline,
)

@Composable
fun GamepadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content,
    )
}
