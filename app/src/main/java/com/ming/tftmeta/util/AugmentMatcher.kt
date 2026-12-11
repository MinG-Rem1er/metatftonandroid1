package com.ming.tftmeta.util

/**
 * Pure fuzzy matcher for augment names read by OCR.
 *
 * OCR text from an augment card usually contains the name plus a long
 * description, so token coverage (how many name tokens appear in the OCR
 * text) is weighted above raw string similarity. Short OCR fragments like
 * "Wait" must never match a longer name such as "Worth the Wait II".
 */
object AugmentMatcher {

    data class Match(val index: Int, val score: Double)

    /** [candidates] holds every known name (vi + en) of each augment. */
    fun bestMatch(rawText: String, candidates: List<List<String>>): Match? {
        val raw = rawText.trim()
        if (raw.length < 3) return null
        val key = VietnameseText.normalizeOcr(raw)
        val norm = VietnameseText.normalize(raw)
        if (key.isEmpty()) return null

        var bestIndex = -1
        var bestScore = 0.0
        var bestLength = 0
        candidates.forEachIndexed { index, names ->
            var score = 0.0
            var longestName = 0
            for (candidate in names) {
                val n = VietnameseText.normalize(candidate)
                if (n.isEmpty()) continue
                longestName = maxOf(longestName, candidate.length)
                // Prefer the exact variant ("Silver Destiny" vs "Silver Destiny++").
                if (raw.contains(candidate, ignoreCase = true)) score = maxOf(score, 0.95)
                score = maxOf(score, when {
                    VietnameseText.normalizeOcr(candidate) == key -> 1.0
                    n == norm -> 1.0
                    // Full augment name found inside the OCR text (name + description).
                    n.length >= 4 && norm.contains(n) -> 0.92
                    // OCR fragment covering most of the name (never a short word).
                    n.length >= 10 && n.contains(norm) && norm.length >= n.length * 0.6 -> 0.85
                    else -> {
                        val coverage = VietnameseText.tokenCoverage(candidate, raw)
                        val similarity = VietnameseText.similarity(candidate, raw)
                        maxOf(
                            if (coverage >= 0.7) 0.65 + coverage * 0.25 else 0.0,
                            if (similarity >= 0.7) similarity * 0.9 else 0.0
                        )
                    }
                })
            }
            // Longer names win ties: "Mô Hình Đa Cấp Độ, Cấp 2" beats a generic prefix.
            if (score > bestScore + 0.001 ||
                (kotlin.math.abs(score - bestScore) <= 0.001 && longestName > bestLength)
            ) {
                bestScore = score
                bestIndex = index
                bestLength = longestName
            }
        }
        return if (bestIndex >= 0 && bestScore >= 0.8) Match(bestIndex, bestScore) else null
    }
}
