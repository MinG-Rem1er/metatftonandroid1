package com.ming.tftmeta.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.ming.tftmeta.data.MetaRepository
import kotlin.math.roundToInt
import com.ming.tftmeta.model.AugmentInfo
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.util.VietnameseText

/** Turns one OCR pass into a structured, UI-agnostic game snapshot. */
object GameStateAnalyzer {

    suspend fun analyze(bitmap: Bitmap, regions: ScreenRegions): GameSnapshot {
        val fullTexts = OcrEngine.recognize(bitmap, 1.25f)
        if (fullTexts.isEmpty()) return GameSnapshot(capturedAt = System.currentTimeMillis())

        // Màn hình chọn lõi: nhận diện từng thẻ tỉ lệ cao hơn bằng cắt + quy phóng.
        val augmentCards = regions.augmentCards.mapNotNull { rect ->
            val text = regionText(bitmap, rect, 2f)
            MetaRepository.augmentFromOcr(text)?.let { DetectedAugment(text, it.id, rect) }
        }
        val hasAugmentTitle = fullTexts.any {
            val n = VietnameseText.normalize(it.text)
            n.contains("nang cap") || n.contains("chon loi") || n.contains("augment") || n.contains("hexcore")
        }
        if (augmentCards.size >= 2 || (hasAugmentTitle && augmentCards.isNotEmpty())) {
            return GameSnapshot(
                kind = ScreenKind.AUGMENT_SELECTION,
                augments = augmentCards,
                capturedAt = System.currentTimeMillis()
            )
        }

        // Cửa hàng: nhận diện từng ôShop đơn lẻ để tênチャンピオン không bị sai chữ.
        val shop = regions.shop.mapIndexed { index, rect ->
            val text = regionText(bitmap, rect, 2f)
            ShopSlot(
                index = index,
                name = text,
                championId = MetaRepository.championFromOcr(text)?.id,
                bounds = rect
            )
        }

        // Bàn cờ + hàng chờ: nhận diện từ toàn màn hình, lọc theo vùng.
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

    /** Cắt vùng, quy phóng và nhận dạng, trả về chuỗi văn bản tốt nhất trong vùng. */
    private suspend fun regionText(bitmap: Bitmap, rect: Rect, scale: Float): String {
        val crop = ScreenRegionCalibrator.crop(bitmap, rect) ?: return ""
        val scaled = if (scale != 1f) {
            Bitmap.createScaledBitmap(crop, (crop.width * scale).roundToInt(), (crop.height * scale).roundToInt(), true)
        } else crop
        val texts = try {
            OcrEngine.recognize(scaled, 1f).map { it.text.trim() }.filter { it.isNotEmpty() }
        } finally {
            crop.recycle()
            if (scaled != crop) scaled.recycle()
        }
        return texts.joinToString(" ")
    }
}
