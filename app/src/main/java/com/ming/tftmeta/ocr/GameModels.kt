package com.ming.tftmeta.ocr

import android.graphics.Rect
import com.ming.tftmeta.model.ScreenKind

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
    val ownedItems: List<String> = emptyList(),
    val augments: List<DetectedAugment> = emptyList(),
    val capturedAt: Long = 0L
)

/** Normalized regions used to crop the screenshot before OCR. Coordinates are in pixels. */
data class ScreenRegions(
    val shop: List<Rect>,
    val board: Rect,
    val bench: Rect,
    val augmentCards: List<Rect>,
    val itemPanel: Rect
)
