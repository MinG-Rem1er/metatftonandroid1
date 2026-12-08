package com.ming.tftmeta.util

import com.ming.tftmeta.model.AugmentTier

/**
 * Tier for augments: score = 0.5 * normalizedWin + 0.3 * normalizedTop4 + 0.2 * normalizedPick.
 * Normalization is relative to the best observed value in the current augment pool.
 * Without a ranked sample (all rates == 0), the tier is UNKNOWN instead of fabricated.
 */
object TierCalculator {

    fun score(winRate: Double, top4Rate: Double, pickRate: Double, best: Triple<Double, Double, Double>): Double {
        val nWin = ratio(winRate, best.first)
        val nTop4 = ratio(top4Rate, best.second)
        val nPick = ratio(pickRate, best.third)
        return (0.5 * nWin + 0.3 * nTop4 + 0.2 * nPick).coerceIn(0.0, 1.0)
    }

    fun tierFor(score: Double): AugmentTier = when {
        score >= 0.85 -> AugmentTier.S
        score >= 0.70 -> AugmentTier.A
        score >= 0.55 -> AugmentTier.B
        score >= 0.40 -> AugmentTier.C
        else -> AugmentTier.D
    }

    fun tierFor(winRate: Double, top4Rate: Double, pickRate: Double, best: Triple<Double, Double, Double>): AugmentTier {
        if (winRate <= 0.0 && top4Rate <= 0.0 && pickRate <= 0.0) return AugmentTier.UNKNOWN
        return tierFor(score(winRate, top4Rate, pickRate, best))
    }

    private fun ratio(value: Double, best: Double): Double =
        if (best <= 0.0) 0.0 else (value / best).coerceIn(0.0, 1.0)
}
