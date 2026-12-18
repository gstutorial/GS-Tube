package com.utube.mobile.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.utube.mobile.engine.AppThemeMode

object YouTubePalette {
    val Red = Color(0xFFFF0033)
    val DarkBackground = Color(0xFF0F0F0F)
    val DarkSurface = Color(0xFF212121)
    val DarkCard = Color(0xFF1A1A1A)
    val DarkPill = Color(0x1FFFFFFF) // translucent white glass pill
    val DarkFrostedBar = Color(0xEB0F0F0F)
    val DarkTextPrimary = Color(0xFFF1F1F1)
    val DarkTextSecondary = Color(0xFFAAAAAA)

    val LightBackground = Color(0xFFFFFFFF)
    val LightSurface = Color(0xFFF2F2F2)
    val LightPill = Color(0x0F000000)
    val LightFrostedBar = Color(0xEBFFFFFF)
    val LightTextPrimary = Color(0xFF0F0F0F)
    val LightTextSecondary = Color(0xFF606060)
}

private val LightColors = lightColorScheme(
    primary = YouTubePalette.Red,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0F0F0F),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF0F0F0F),
    onSecondary = Color.White,
    background = YouTubePalette.LightBackground,
    onBackground = YouTubePalette.LightTextPrimary,
    surface = YouTubePalette.LightBackground,
    onSurface = YouTubePalette.LightTextPrimary,
    surfaceVariant = YouTubePalette.LightSurface,
    onSurfaceVariant = YouTubePalette.LightTextSecondary,
    outline = Color(0xFFE5E5E5)
)

private val DarkColors = darkColorScheme(
    primary = YouTubePalette.Red,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF1F1F1),
    onPrimaryContainer = Color(0xFF0F0F0F),
    secondary = Color(0xFFF1F1F1),
    onSecondary = Color(0xFF0F0F0F),
    background = YouTubePalette.DarkBackground,
    onBackground = YouTubePalette.DarkTextPrimary,
    surface = YouTubePalette.DarkBackground,
    onSurface = YouTubePalette.DarkTextPrimary,
    surfaceVariant = YouTubePalette.DarkSurface,
    onSurfaceVariant = YouTubePalette.DarkTextSecondary,
    outline = Color(0xFF2E2E2E)
)

private val AmoledColors = DarkColors.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceVariant = Color(0xFF141414)
)

@Composable
fun UTubeTheme(
    themeMode: AppThemeMode,
    dynamicColor: Boolean,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }

    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) {
                val base = dynamicDarkColorScheme(context)
                if (themeMode == AppThemeMode.AMOLED) base.copy(background = Color.Black, surface = Color.Black) else base
            } else {
                dynamicLightColorScheme(context)
            }
        }
        themeMode == AppThemeMode.AMOLED -> AmoledColors
        useDark -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme
    ) {
        Surface(
            color = colorScheme.background,
            contentColor = colorScheme.onBackground,
            content = content
        )
    }
}
