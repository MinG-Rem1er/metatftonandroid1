package com.ming.tftmeta.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import com.ming.tftmeta.data.MetaRepository
import kotlin.math.roundToInt
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.util.VietnameseText

/** Turns one OCR pass into a structured, UI-agnostic game snapshot. */
object GameStateAnalyzer {

    private const val TAG = "TFT-OCR"

    suspend fun analyze(bitmap: Bitmap, regions: ScreenRegions): GameSnapshot {
        val fullTexts = OcrEngine.recognize(bitmap)
        if (fullTexts.isEmpty()) {
            Log.d(TAG, "OCR rỗng cho khung ${bitmap.width}x${bitmap.height}")
            return GameSnapshot(capturedAt = System.currentTimeMillis())
        }
        Log.d(TAG, "OCR ${fullTexts.size} dòng: " + fullTexts.joinToString(" | ") { it.text }.take(600))

        // Augment choice: three centred cards. For each card try the crop OCR and the
        // full-screen lines inside it, keeping whichever matches an augment better.
        val matches = arrayOfNulls<DetectedAugment>(regions.augmentCards.size)
        val matchScores = DoubleArray(regions.augmentCards.size)
        regions.augmentCards.forEachIndexed { index, rect ->
            val cropText = regionText(bitmap, rect, 1f)
            val linesText = fullTexts.filter { it.bounds.centerInside(rect) }
                .sortedByDescending { it.text.length }
                .joinToString(" ") { it.text }
            val best = listOf(cropText, linesText).filter { it.isNotBlank() }
                .mapNotNull { text ->
                    MetaRepository.augmentMatchFromOcr(text)?.let { (info, score) -> Triple(text, info, score) }
                }
                .maxByOrNull { it.third }
            if (best != null) {
                matches[index] = DetectedAugment(best.first, best.second.id, rect)
                matchScores[index] = best.third
            }
        }

        // Fallback: match augment names from the whole OCR output and assign them to the
        // card column they sit in. This survives wrong crop regions.
        fullTexts.forEach { line ->
            val cx = line.bounds.centerX()
            val cy = line.bounds.centerY()
            if (cy < bitmap.height * 0.10f || cy > bitmap.height * 0.85f) return@forEach
            val index = regions.augmentCards.indexOfFirst { cx in it.left..it.right }
            if (index < 0 || (matches[index] != null && matchScores[index] >= 0.9)) return@forEach
            val matched = MetaRepository.augmentMatchFromOcr(line.text) ?: return@forEach
            if (matches[index] == null || matched.second > matchScores[index]) {
                matches[index] = DetectedAugment(line.text, matched.first.id, regions.augmentCards[index])
                matchScores[index] = matched.second
            }
        }
        val fromCards = matches.filterNotNull()

        val hasAugmentTitle = fullTexts.any { t ->
            val n = VietnameseText.normalize(t.text)
            n.contains("choose one") || n.contains("chon mot") || n.contains("chon loi") ||
                n.contains("chon 1") || n.contains("nang cap") || n.contains("augment") ||
                n.contains("hexcore")
        }
        Log.i(TAG, "augment title=$hasAugmentTitle cards=${fromCards.map { "${it.augmentId}@${it.bounds.left}" }}")
        if (fromCards.size >= 2 || (hasAugmentTitle && fromCards.isNotEmpty())) {
            return GameSnapshot(
                kind = ScreenKind.AUGMENT_SELECTION,
                augments = fromCards,
                capturedAt = System.currentTimeMillis()
            )
        }

        // Shop / bench / board are only used for pivot hints now (no drawing).
        val shop = regions.shop.mapIndexed { index, rect ->
            val candidates = fullTexts.filter { it.bounds.centerInside(rect) }
            val label = candidates.maxByOrNull { it.text.length }?.text?.trim().orEmpty()
            ShopSlot(
                index = index,
                name = label,
                championId = MetaRepository.championFromOcr(label)?.id,
                bounds = rect
            )
        }
        val owned = (fullTexts.filter { it.bounds.centerInside(regions.board) } +
            fullTexts.filter { it.bounds.centerInside(regions.bench) })
            .mapNotNull { MetaRepository.championFromOcr(it.text)?.id }
            .distinct()
        val ownedItems = fullTexts.filter { it.bounds.centerInside(regions.itemPanel) }
            .mapNotNull { text ->
                val key = VietnameseText.normalize(text.text)
                MetaRepository.catalog.value.items.firstOrNull {
                    VietnameseText.normalize(it.nameVi) == key || VietnameseText.normalize(it.nameEn) == key
                }?.id
            }.distinct()

        return GameSnapshot(
            kind = ScreenKind.BOARD_OR_SHOP,
            shop = shop,
            ownedChampionIds = owned,
            ownedItems = ownedItems,
            capturedAt = System.currentTimeMillis()
        )
    }

    /** Kiểm tra điểm giữa của một bounds có nằm trong vùng. */
    private fun Rect.centerInside(other: Rect): Boolean {
        val cx = (left + right) / 2
        val cy = (top + bottom) / 2
        return cx in other.left..other.right && cy in other.top..other.bottom
    }

    /** Cắt vùng và nhận diện ở độ phân giải gốc (không tự phóng to đè lên bounds). */
    private suspend fun regionText(bitmap: Bitmap, rect: Rect, @Suppress("UNUSED_PARAMETER") scale: Float): String {
        val crop = ScreenRegionCalibrator.crop(bitmap, rect) ?: return ""
        return try {
            OcrEngine.recognize(crop).map { it.text.trim() }.filter { it.isNotEmpty() }
                .joinToString(" ")
        } finally {
            crop.recycle()
        }
    }
}
