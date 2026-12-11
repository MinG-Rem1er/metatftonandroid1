package com.ming.tftmeta.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import com.ming.tftmeta.data.MetaRepository
import kotlin.math.roundToInt
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.util.OcrTextParsers
import com.ming.tftmeta.util.ShopPairCalculator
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

        // HUD facts used by the economy assistant and the match history, parsed from
        // the same OCR pass (no extra ML Kit calls).
        val allLineTexts = fullTexts.map { it.text }
        val stage = OcrTextParsers.stage(fullTexts.filter {
            it.bounds.centerY() < bitmap.height * 0.18f
        }.map { it.text }) ?: OcrTextParsers.stage(allLineTexts)
        val level = OcrTextParsers.level(allLineTexts)
        val gold = OcrTextParsers.gold(fullTexts.filter {
            val cx = it.bounds.centerX() / bitmap.width.toFloat()
            val cy = it.bounds.centerY() / bitmap.height.toFloat()
            cx in 0.80f..0.995f && cy in 0.70f..0.92f
        }.map { t -> t.text })
        val endPlacement = OcrTextParsers.endPlacement(allLineTexts)

        // Augment choice: three centred cards. First the cheap full-screen pass: match
        // augment names and assign each hit to the card column it sits in.
        val matches = arrayOfNulls<DetectedAugment>(regions.augmentCards.size)
        val matchScores = DoubleArray(regions.augmentCards.size)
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

        val hasAugmentTitle = fullTexts.any { t ->
            val n = VietnameseText.normalize(t.text)
            n.contains("choose one") || n.contains("chon mot") || n.contains("chon loi") ||
                n.contains("chon 1") || n.contains("chon nang cap")
        }

        // Only on the augment-choice screen, run per-card crop OCR as a fallback for
        // cards the full-screen pass could not match (saves three ML Kit calls per scan
        // during normal gameplay).
        if (hasAugmentTitle || matches.count { it != null } >= 3) {
            regions.augmentCards.forEachIndexed { index, rect ->
                if (matches[index] != null) return@forEachIndexed
                val cropText = regionText(bitmap, rect, 1f)
                if (cropText.isBlank()) return@forEachIndexed
                val matched = MetaRepository.augmentMatchFromOcr(cropText) ?: return@forEachIndexed
                matches[index] = DetectedAugment(cropText, matched.first.id, rect)
                matchScores[index] = matched.second
            }
        }
        val fromCards = matches.filterNotNull()

        Log.i(TAG, "augment title=$hasAugmentTitle cards=${fromCards.map { "${it.augmentId}@${it.bounds.left}" }}")
        if ((hasAugmentTitle && fromCards.isNotEmpty()) || fromCards.size >= 3) {
            return GameSnapshot(
                kind = ScreenKind.AUGMENT_SELECTION,
                augments = fromCards,
                gold = gold,
                level = level,
                stage = stage,
                endPlacement = endPlacement,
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
        val ownedCounts = (fullTexts.filter { it.bounds.centerInside(regions.board) } +
            fullTexts.filter { it.bounds.centerInside(regions.bench) })
            .mapNotNull { MetaRepository.championFromOcr(it.text)?.id }
            .groupingBy { it }.eachCount()
        val owned = ownedCounts.keys.toList()
        val shopPairHints = ShopPairCalculator.hints(
            shop.mapNotNull { it.championId }, ownedCounts
        )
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
            ownedCounts = ownedCounts,
            ownedItems = ownedItems,
            shopPairHints = shopPairHints,
            gold = gold,
            level = level,
            stage = stage,
            endPlacement = endPlacement,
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
