package com.ming.tftmeta.ocr

import android.graphics.Rect
import kotlin.math.roundToInt

/**
 * Computes TFT Mobile UI regions as fractions of the actual display size.
 * TFT Mobile is a LANDSCAPE game: width > height. The old portrait fractions
 * (shop at y=0.79..0.975) never matched the landscape layout in the screenshots,
 * which is why shop/augment OCR found nothing. Fractions below are calibrated
 * for landscape (cards roughly x=0.16..0.37 / 0.39..0.61 / 0.63..0.84,
 * y=0.22..0.74 in the reference screenshot).
 */
object ScreenRegionCalibrator {

    fun calibrate(width: Int, height: Int): ScreenRegions {
        val landscape = width > height
        if (!landscape) {
            // Portrait fallback (lobby / non-game screens).
            val side = 0.045f
            val shop = (0 until 5).map { i ->
                val l = (width * (side + i * (1f - 2 * side) / 5f)).roundToInt()
                val r = (width * (side + (i + 1) * (1f - 2 * side) / 5f)).roundToInt()
                Rect(l, (height * 0.815f).roundToInt(), r, (height * 0.975f).roundToInt())
            }
            val augLeft = width * 0.07f
            val cardW = (width * 0.86f) / 3f
            val aug = (0 until 3).map { i ->
                Rect((augLeft + i * cardW).roundToInt(), (height * 0.27f).roundToInt(),
                    (augLeft + (i + 1) * cardW).roundToInt(), (height * 0.68f).roundToInt())
            }
            return ScreenRegions(
                shop,
                Rect(0, (height * 0.30f).roundToInt(), width, (height * 0.73f).roundToInt()),
                Rect(0, (height * 0.735f).roundToInt(), width, (height * 0.815f).roundToInt()),
                aug,
                Rect((width * 0.55f).roundToInt(), (height * 0.70f).roundToInt(), width, (height * 0.80f).roundToInt())
            )
        }

        // Landscape (in-game): shop is along the bottom edge, bench just above it.
        val shop = (0 until 5).map { i ->
            val l = (width * (0.265f + i * 0.094f)).roundToInt()
            val r = (width * (0.265f + (i + 1) * 0.094f)).roundToInt()
            Rect(l, (height * 0.84f).roundToInt(), r, (height * 0.985f).roundToInt())
        }
        val board = Rect(
            (width * 0.10f).roundToInt(), (height * 0.18f).roundToInt(),
            (width * 0.90f).roundToInt(), (height * 0.70f).roundToInt()
        )
        val bench = Rect(
            (width * 0.20f).roundToInt(), (height * 0.72f).roundToInt(),
            (width * 0.80f).roundToInt(), (height * 0.84f).roundToInt()
        )
        // Augment choice: three tall cards in the centre (see screenshot).
        val augCards = listOf(0.155f to 0.365f, 0.390f to 0.610f, 0.630f to 0.845f).map { (l, r) ->
            Rect(
                (width * l).roundToInt(), (height * 0.20f).roundToInt(),
                (width * r).roundToInt(), (height * 0.75f).roundToInt()
            )
        }
        return ScreenRegions(shop, board, bench, augCards,
            Rect((width * 0.75f).roundToInt(), (height * 0.60f).roundToInt(), width, (height * 0.84f).roundToInt()))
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
