package com.ming.tftmeta.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0B0E14)
val SurfaceCard = Color(0xFF151B26)
val SurfaceElevated = Color(0xFF1E2636)
val GoldAccent = Color(0xFFF0B90B)
val CyanAccent = Color(0xFF00E5FF)
val GreenPositive = Color(0xFF4ADE80)
val TextPrimary = Color(0xFFF3F4F6)
val TextSecondary = Color(0xFF9CA3AF)
val TierSColor = Color(0xFFFF4D4F)
val TierAColor = Color(0xFFFFA940)
val TierBColor = Color(0xFF40A9FF)

private val DarkColors = darkColorScheme(
    primary = GoldAccent,
    secondary = CyanAccent,
    background = BgDark,
    surface = SurfaceCard,
    surfaceVariant = SurfaceElevated,
    onPrimary = Color(0xFF0B0E14),
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary
)

@Composable
fun TFTMetaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}
