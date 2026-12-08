package com.ming.tftmeta.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ming.tftmeta.data.AssetMapper
import com.ming.tftmeta.model.AppLocale
import com.ming.tftmeta.model.BoardUnit
import com.ming.tftmeta.model.Champion
import com.ming.tftmeta.model.ItemInfo
import com.ming.tftmeta.ui.theme.*

/** Loads a CDRagon icon with a placeholder and an automatic `latest` retry on a bad patch URL. */
@Composable
fun GameImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholderColor: Color = SurfaceElevated
) {
    var useFallback by remember(url) { mutableStateOf(false) }
    var failedFallback by remember(url) { mutableStateOf(false) }
    val actual = if (useFallback) AssetMapper.fallbackUrl(url) else url
    val placeholder = ColorPainter(placeholderColor)
    if (url.isBlank() || failedFallback) {
        Box(modifier.background(placeholderColor, RoundedCornerShape(4.dp)))
        return
    }
    AsyncImage(
        model = actual,
        contentDescription = contentDescription,
        modifier = modifier,
        placeholder = placeholder,
        error = placeholder,
        fallback = placeholder,
        onError = {
            if (!useFallback && AssetMapper.fallbackUrl(url) != url) useFallback = true
            else failedFallback = true
        }
    )
}

@Composable
fun ChampionAvatar(
    champion: Champion,
    patch: String,
    modifier: Modifier = Modifier,
    showName: Boolean = true,
    locale: AppLocale = AppLocale.VI,
    fixedSize: Int? = 44
) {
    val border = costColor(champion.cost)
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = (if (fixedSize != null) Modifier.size(fixedSize.dp)
            else Modifier.fillMaxWidth().aspectRatio(1f))
                .clip(RoundedCornerShape(8.dp))
                .background(border.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                .border(1.5.dp, border, RoundedCornerShape(8.dp))
        ) {
            GameImage(
                url = AssetMapper.championSquare(champion.squareIcon.ifBlank { champion.icon }, patch),
                contentDescription = champion.name(locale),
                modifier = Modifier.fillMaxSize()
            )
            Text(
                text = "${champion.cost}",
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(border, RoundedCornerShape(4.dp))
                    .padding(horizontal = 3.dp)
            )
        }
        if (showName) {
            Text(
                text = champion.name(locale),
                color = TextPrimary,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ItemIcon(
    item: ItemInfo?,
    name: String,
    patch: String,
    modifier: Modifier = Modifier,
    size: Int = 36,
    locale: AppLocale = AppLocale.VI
) {
    val label = item?.name(locale) ?: name
    Column(modifier = modifier.width(size.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(SurfaceElevated, RoundedCornerShape(6.dp))
                .border(1.dp, GoldAccent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
        ) {
            GameImage(
                url = AssetMapper.itemIcon(item?.icon, patch),
                contentDescription = label,
                modifier = Modifier.fillMaxSize()
            )
        }
        Text(text = label, color = TextSecondary, fontSize = 8.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StatChip(label: String, value: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .glassChip()
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = label, color = TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.width(4.dp))
        Text(text = value, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SectionTitle(text: String, color: Color = GoldAccent) {
    Text(text = text.uppercase(), color = color, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp)
}

/**
 * 4 rows x 7 columns pointy-hex board drawn on a Compose Canvas.
 * The carry cell is highlighted in gold; [highlightChampionId] adds a cyan ring.
 */
@Composable
fun TftHexBoard(
    board: List<BoardUnit>,
    modifier: Modifier = Modifier,
    highlightChampionId: String? = null,
    locale: AppLocale = AppLocale.VI
) {
    Canvas(modifier = modifier.fillMaxWidth().heightIn(min = 160.dp)) {
        val cellW = size.width / 7.5f
        val cellH = size.height / 4.6f
        val rx = cellW * 0.47f
        val ry = cellH * 0.44f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = minOf(cellW, cellH) * 0.26f
        }
        for (row in 0..3) {
            for (col in 0..6) {
                val unit = board.firstOrNull { it.row == row && it.col == col }
                val cx = cellW * 0.5f + col * cellW + (if (row % 2 == 1) cellW * 0.5f else 0f)
                val cy = cellH * 0.55f + row * cellH
                val hex = Path().apply {
                    moveTo(cx, cy - ry)
                    lineTo(cx + rx, cy - ry / 2)
                    lineTo(cx + rx, cy + ry / 2)
                    lineTo(cx, cy + ry)
                    lineTo(cx - rx, cy + ry / 2)
                    lineTo(cx - rx, cy - ry / 2)
                    close()
                }
                val highlight = unit?.champion?.id == highlightChampionId
                val fill = when {
                    unit == null -> Color(0xFF171C2B)
                    highlight -> CyanAccent.copy(alpha = 0.42f)
                    else -> costColor(unit.champion.cost).copy(alpha = 0.34f)
                }
                val stroke = when {
                    highlight -> CyanAccent
                    unit?.isCarry == true -> GoldAccent
                    else -> Color(0xFF333C57)
                }
                drawPath(path = hex, color = fill)
                drawPath(path = hex, color = stroke, style = androidx.compose.ui.graphics.drawscope.Stroke(width = if (highlight || unit?.isCarry == true) 3f else 1.5f))
                if (unit != null) {
                    paint.color = android.graphics.Color.WHITE
                    val label = unit.champion.name(locale).take(6)
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawText(label, cx, cy + paint.textSize * 0.32f, paint)
                    }
                    if (unit.isThreeStar) {
                        paint.color = android.graphics.Color.parseColor("#F0B90B")
                        paint.textSize = minOf(cellW, cellH) * 0.20f
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawText("★★★", cx, cy - ry * 0.45f, paint)
                        }
                        paint.textSize = minOf(cellW, cellH) * 0.26f
                    }
                } else {
                    drawCircle(color = Color(0xFF2A3149), radius = 2.5f, center = Offset(cx, cy))
                }
            }
        }
    }
}
