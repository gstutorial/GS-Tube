package com.gstube.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TvColors {
    val Background = Color(0xFF0F0F0F)
    val SurfaceElevated = Color(0xFF1A1A1D)
    val SurfaceCard = Color(0xFF1E1E22)
    val GlassPill = Color(0x36FFFFFF)
    val GlassDark = Color(0xC8141416)
    val FocusFill = Color(0xFFF1F1F1)
    val FocusText = Color(0xFF0F0F0F)
    val TextPrimary = Color(0xFFF1F1F1)
    val TextSecondary = Color(0xFFAAAAAA)
    val Red = Color(0xFFFF0033)
    val BlueUnread = Color(0xFF3EA6FF)
    val KidsAccent = Color(0xFF36C2FF)
}

private val TvColorScheme = darkColorScheme(
    primary = TvColors.Red,
    onPrimary = Color.White,
    background = TvColors.Background,
    onBackground = TvColors.TextPrimary,
    surface = TvColors.SurfaceElevated,
    onSurface = TvColors.TextPrimary,
    surfaceVariant = TvColors.SurfaceCard,
    onSurfaceVariant = TvColors.TextSecondary
)

@Composable
fun GSTubeTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TvColorScheme,
        content = content
    )
}
