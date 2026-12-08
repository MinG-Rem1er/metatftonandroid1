package com.ming.tftmeta.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Modern minimal dark surface, with glassmorphism layering (translucent fills
// + hairline light edges) added on top instead of flat solid cards.
val BgDark = Color(0xFF0B0E1A)
val BgGlowTop = Color(0xFF141B38)
val BgGlowBottom = Color(0xFF070912)
val SurfaceCard = Color(0xFF171C2F)
val SurfaceElevated = Color(0xFF232946)
val BorderSubtle = Color(0xFF2E375C)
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

val GlassFill = Color(0xFF222A4D).copy(alpha = 0.55f)
val GlassFillSoft = Color(0xFF1A213F).copy(alpha = 0.45f)
val GlassEdge = Color.White.copy(alpha = 0.14f)
val GlassEdgeGold = GoldAccent.copy(alpha = 0.55f)

val PageGradient = Brush.verticalGradient(listOf(BgGlowTop, BgDark, BgGlowBottom))
val CardGradient = Brush.linearGradient(
    listOf(Color(0xFF1E2547).copy(alpha = 0.92f), Color(0xFF12172B).copy(alpha = 0.96f))
)

/** Shared screen gutter so every tab aligns to شم same edge. */
val ScreenPadding = PaddingValues(horizontal = 12.dp)

fun Modifier.glassPanel(radius: Int = 16, goldEdge: Boolean = false): Modifier = this
    .clip(RoundedCornerShape(radius.dp))
    .background(CardGradient, RoundedCornerShape(radius.dp))
    .border(1.dp, if (goldEdge) GlassEdgeGold else GlassEdge, RoundedCornerShape(radius.dp))

fun Modifier.glassChip(): Modifier = this
    .clip(RoundedCornerShape(999.dp))
    .background(GlassFill, RoundedCornerShape(999.dp))
    .border(1.dp, GlassEdge, RoundedCornerShape(999.dp))

/** Full-screen gradient backdrop that sits behind Scaffold content. */
@Composable
fun PageBackground() {
    Box(modifier = Modifier.fillMaxSize().background(PageGradient))
}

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
