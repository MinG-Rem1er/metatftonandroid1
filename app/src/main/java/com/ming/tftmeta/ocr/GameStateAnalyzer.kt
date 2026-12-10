package com.ming.tftmeta.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.ming.tftmeta.data.MetaRepository
import kotlin.math.roundToInt
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.util.VietnameseText

/** Turns one OCR pass into a structured, UI-agnostic game snapshot. */
object GameStateAnalyzer {

    suspend fun analyze(bitmap: Bitmap, regions: ScreenRegions): GameSnapshot {
        val fullTexts = OcrEngine.recognize(bitmap)
        if (fullTexts.isEmpty()) return GameSnapshot(capturedAt = System.currentTimeMillis())

        // Augment choice: three centred cards. Prefer per-card crops; fall back to
        // full-screen lines inside each card so a weak crop never hides the badges.
        val fromCards = regions.augmentCards.mapNotNull { rect ->
            val text = regionText(bitmap, rect, 1f)
            val matchedText = text.ifBlank {
                fullTexts.filter { it.bounds.centerInside(rect) }
                    .sortedByDescending { it.text.length }
                    .joinToString(" ") { it.text }
            }
            MetaRepository.augmentFromOcr(matchedText)?.let { DetectedAugment(matchedText, it.id, rect) }
        }
        val hasAugmentTitle = fullTexts.any { t ->
            val n = VietnameseText.normalize(t.text)
            n.contains("choose one") || n.contains("chon loi") || n.contains("nang cap") ||
                n.contains("augment") || n.contains("hexcore")
        } || fromCards.size >= 2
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
            OcrEngine.recognize(crop, 1f).map { it.text.trim() }.filter { it.isNotEmpty() }
                .joinToString(" ")
        } finally {
            crop.recycle()
        }
    }
}
