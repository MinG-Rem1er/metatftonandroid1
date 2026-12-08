package com.ming.tftmeta.ocr

import android.graphics.Rect
import kotlin.math.roundToInt

/**
 * Computes TFT Mobile UI regions as fractions of the actual display size. Fractions were
 * derived from a 19.5:9 portrait layout; tablets are handled by shrinking the side margins.
 */
object ScreenRegionCalibrator {

    fun calibrate(width: Int, height: Int): ScreenRegions {
        val wide = width.toFloat() / height.toFloat() > 0.62f
        val side = if (wide) 0.09f else 0.045f
        val shopTop = if (wide) 0.79f else 0.815f
        val shopBottom = 0.975f

        val shop = (0 until 5).map { index ->
            val left = (width * (side + index * (1f - 2 * side) / 5f)).roundToInt()
            val right = (width * (side + (index + 1) * (1f - 2 * side) / 5f)).roundToInt()
            Rect(left, (height * shopTop).roundToInt(), right, (height * shopBottom).roundToInt())
        }

        val board = Rect(
            (width * (side + 0.03f)).roundToInt(),
            (height * 0.30f).roundToInt(),
            (width * (1f - side - 0.03f)).roundToInt(),
            (height * 0.73f).roundToInt()
        )
        val bench = Rect(
            (width * (side + 0.02f)).roundToInt(),
            (height * 0.735f).roundToInt(),
            (width * (1f - side - 0.02f)).roundToInt(),
            (height * shopTop).roundToInt()
        )

        val augLeft = width * if (wide) 0.16f else 0.07f
        val augRight = width * (1f - if (wide) 0.16f else 0.07f)
        val cardW = (augRight - augLeft) / 3f
        val augTop = height * 0.27f
        val augBottom = height * 0.68f
        val augmentCards = (0 until 3).map { i ->
            Rect(
                (augLeft + i * cardW).roundToInt(),
                augTop.roundToInt(),
                (augLeft + (i + 1) * cardW).roundToInt(),
                augBottom.roundToInt()
            )
        }

        val itemPanel = Rect(
            (width * (1f - side - 0.30f)).roundToInt(),
            (height * 0.70f).roundToInt(),
            (width * (1f - side)).roundToInt(),
            (height * 0.80f).roundToInt()
        )

        return ScreenRegions(shop, board, bench, augmentCards, itemPanel)
    }

    fun crop(source: android.graphics.Bitmap, rect: Rect): android.graphics.Bitmap? {
        val clipped = Rect(
            rect.left.coerceIn(0, source.width),
            rect.top.coerceIn(0, source.height),
            rect.right.coerceIn(0, source.width),
            rect.bottom.coerceIn(0, source.height)
        )
        if (clipped.width() < 4 || clipped.height() < 4) return null
        return android.graphics.Bitmap.createBitmap(source, clipped.left, clipped.top, clipped.width(), clipped.height())
    }
}
