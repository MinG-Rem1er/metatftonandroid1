package com.ming.tftmeta.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.model.AugmentInfo
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.util.VietnameseText

/** Turns one OCR pass into a structured, UI-agnostic game snapshot. */
object GameStateAnalyzer {

    suspend fun analyze(bitmap: Bitmap, regions: ScreenRegions): GameSnapshot {
        val texts = OcrEngine.recognize(bitmap)
        if (texts.isEmpty()) return GameSnapshot(capturedAt = System.currentTimeMillis())

        val augmentCards = detectAugments(texts, regions.augmentCards)
        val hasAugmentTitle = texts.any {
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

        val shop = regions.shop.mapIndexed { index, rect ->
            val candidates = texts.filter { it.bounds.centerInside(rect) }
                .sortedByDescending { it.text.length }
            val label = candidates.firstOrNull()?.text?.trim().orEmpty()
            ShopSlot(
                index = index,
                name = label,
                championId = MetaRepository.championFromOcr(label)?.id,
                bounds = rect
            )
        }
        val owned = (texts.filter { it.bounds.centerInside(regions.board) } +
            texts.filter { it.bounds.centerInside(regions.bench) })
            .mapNotNull { MetaRepository.championFromOcr(it.text)?.id }
            .distinct()
        val ownedItems = texts.filter { it.bounds.centerInside(regions.itemPanel) }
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

    private fun detectAugments(texts: List<RecognizedText>, cards: List<Rect>): List<DetectedAugment> {
        val found = mutableListOf<DetectedAugment>()
        for (card in cards) {
            val inside = texts.filter { it.bounds.centerInside(card) }
            val match: Pair<RecognizedText, AugmentInfo>? = inside.asSequence()
                .mapNotNull { text -> MetaRepository.augmentFromOcr(text.text)?.let { text to it } }
                .firstOrNull()
            if (match != null) {
                found.add(DetectedAugment(match.first.text, match.second.id, card))
            }
        }
        return found
    }

    private fun Rect.centerInside(other: Rect): Boolean {
        val cx = (left + right) / 2
        val cy = (top + bottom) / 2
        return cx in other.left..other.right && cy in other.top..other.bottom
    }
}
