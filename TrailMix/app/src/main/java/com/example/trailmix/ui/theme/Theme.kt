package com.example.trailmix.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val OnBright = Color(0xFF151515)
private val OnDeep = Color.White

@Composable
fun TrailMixTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accent: AccentColor = AccentColor.DEFAULT,
    content: @Composable () -> Unit
) {
    // Neutral surfaces; the accent supplies all of the "trim" roles
    // (buttons, toggles, section labels, nav indicator, cursor, progress).
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = accent.darkPrimary,
            onPrimary = OnBright,
            primaryContainer = accent.darkContainer,
            onPrimaryContainer = Color(0xFFF5F5F5),
            secondary = accent.darkPrimary,
            onSecondary = OnBright,
            secondaryContainer = accent.darkContainer,
            onSecondaryContainer = Color(0xFFF5F5F5),
            tertiary = accent.darkPrimary,
            onTertiary = OnBright,
            inversePrimary = accent.lightPrimary,
            surfaceTint = accent.darkPrimary
        )
    } else {
        lightColorScheme(
            primary = accent.lightPrimary,
            onPrimary = if (accent == AccentColor.YELLOW) OnBright else OnDeep,
            primaryContainer = accent.lightContainer,
            onPrimaryContainer = OnBright,
            secondary = accent.lightPrimary,
            onSecondary = OnDeep,
            secondaryContainer = accent.lightContainer,
            onSecondaryContainer = OnBright,
            tertiary = accent.lightPrimary,
            onTertiary = OnDeep,
            inversePrimary = accent.darkPrimary,
            surfaceTint = accent.lightPrimary
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
