package com.ming.tftmeta.overlay

import android.graphics.Rect
import com.ming.tftmeta.model.CompMatchResult
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.model.TeamComp

data class ShopHighlight(
    val bounds: Rect,
    val label: String,
    val color: Int
)

data class AugmentBadge(
    val bounds: Rect,
    val tier: String,
    val color: Int,
    val stats: String
)

enum class QuickTab { PINNED, PIVOT, SETTINGS }

data class OverlayUiState(
    val pinned: TeamComp? = null,
    val screenKind: ScreenKind = ScreenKind.UNKNOWN,
    val highlights: List<ShopHighlight> = emptyList(),
    val badges: List<AugmentBadge> = emptyList(),
    val pivots: List<CompMatchResult> = emptyList(),
    val tab: QuickTab = QuickTab.PINNED,
    val shopRead: Boolean = true,
    val augmentRead: Boolean = true,
    val captureRunning: Boolean = false,
    val lastScan: Long = 0L,
    val status: String = ""
)
