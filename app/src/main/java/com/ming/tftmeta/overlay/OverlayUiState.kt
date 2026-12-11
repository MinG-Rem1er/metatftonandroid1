package com.ming.tftmeta.overlay

import android.graphics.Rect
import com.ming.tftmeta.model.CompMatchResult
import com.ming.tftmeta.model.ScreenKind
import com.ming.tftmeta.model.TeamComp

/**
 * Tier badge (S/A/B/C/D) painted on each augment card in game.
 * No shop highlights anymore — see OverlayDrawView.
 */
data class AugmentBadge(
    val bounds: Rect,
    val tier: String,
    val color: Int,
    val stats: String,
    val name: String = ""
)

enum class QuickTab { PINNED, PIVOT, SETTINGS }

data class OverlayUiState(
    val pinned: TeamComp? = null,
    val screenKind: ScreenKind = ScreenKind.UNKNOWN,
    val badges: List<AugmentBadge> = emptyList(),
    val pivots: List<CompMatchResult> = emptyList(),
    val tab: QuickTab = QuickTab.PINNED,
    val augmentRead: Boolean = true,
    val captureRunning: Boolean = false,
    val lastScan: Long = 0L,
    val shopHints: List<String> = emptyList(),
    val economy: String = "",
    val status: String = ""
)
