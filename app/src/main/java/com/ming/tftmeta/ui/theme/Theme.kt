package com.ming.tftmeta.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0F111A)
val SurfaceCard = Color(0xFF1A1D2E)
val SurfaceElevated = Color(0xFF252A40)
val BorderSubtle = Color(0xFF2E3450)
val GoldAccent = Color(0xFFF0B90B)
val CyanAccent = Color(0xFF00E5FF)
val GreenPositive = Color(0xFF4ADE80)
val RedNegative = Color(0xFFFF4D4F)
val TextPrimary = Color(0xFFF3F4F6)
val TextSecondary = Color(0xFF9CA3AF)
val TierSColor = Color(0xFFFFC83D)
val TierAColor = Color(0xFFA855F7)
val TierBColor = Color(0xFF22C55E)
val TierCColor = Color(0xFF9CA3AF)
val TierDColor = Color(0xFF8B5E3C)

fun tierColor(tierLabel: String): Color = when (tierLabel.uppercase()) {
    "S" -> TierSColor
    "A" -> TierAColor
    "B" -> TierBColor
    "C" -> TierCColor
    "D" -> TierDColor
    else -> TextSecondary
}

fun costColor(cost: Int): Color = when (cost) {
    1 -> Color(0xFF9CA3AF)
    2 -> Color(0xFF22C55E)
    3 -> Color(0xFF3B82F6)
    4 -> Color(0xFFA855F7)
    5 -> Color(0xFFF59E0B)
    7 -> Color(0xFFFFD700)
    else -> Color.Gray
}

private val DarkColors = darkColorScheme(
    primary = GoldAccent,
    secondary = CyanAccent,
    tertiary = GreenPositive,
    background = BgDark,
    surface = SurfaceCard,
    surfaceVariant = SurfaceElevated,
    onPrimary = BgDark,
    onSecondary = BgDark,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
    error = RedNegative,
    outline = BorderSubtle
)

@Composable
fun TFTMetaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
