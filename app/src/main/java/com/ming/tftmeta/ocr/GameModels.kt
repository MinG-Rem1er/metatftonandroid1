package com.ming.tftmeta.ocr

import android.graphics.Rect
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.util.ShopPairHint

data class RecognizedText(val text: String, val bounds: Rect)

data class ShopSlot(
    val index: Int,
    val name: String,
    val championId: String?,
    val bounds: Rect
)

data class DetectedAugment(
    val name: String,
    val augmentId: String?,
    val bounds: Rect
)

data class GameSnapshot(
    val kind: ScreenKind = ScreenKind.UNKNOWN,
    val shop: List<ShopSlot> = emptyList(),
    val ownedChampionIds: List<String> = emptyList(),
    val ownedCounts: Map<String, Int> = emptyMap(),
    val ownedItems: List<String> = emptyList(),
    val shopPairHints: List<ShopPairHint> = emptyList(),
    val augments: List<DetectedAugment> = emptyList(),
    val gold: Int? = null,
    val level: Int? = null,
    val stage: String? = null,
    val endPlacement: Int? = null,
    val capturedAt: Long = 0L
)

/** One finished game remembered by [GameStateBus]. */
data class MatchRecord(val placement: Int, val atMillis: Long)

/** Normalized regions used to crop the screenshot before OCR. Coordinates are in pixels. */
data class ScreenRegions(
    val shop: List<Rect>,
    val board: Rect,
    val bench: Rect,
    val augmentCards: List<Rect>,
    val itemPanel: Rect
)
