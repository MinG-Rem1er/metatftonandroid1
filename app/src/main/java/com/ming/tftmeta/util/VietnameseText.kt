package com.ming.tftmeta.util

import java.text.Normalizer

/** Accent-insensitive matching for Vietnamese (also handles đ/Đ and English text). */
object VietnameseText {

    fun normalize(input: String): String {
        val lower = input.lowercase()
        val withD = lower.replace('đ', 'd').replace('Đ', 'd')
        return Normalizer.normalize(withD, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
    }

    /** Every normalized query token must appear in at least one of the haystack fields. */
    fun matches(query: String, vararg fields: String?): Boolean {
        val q = normalize(query)
        if (q.isEmpty()) return true
        val haystack = fields.filterNotNull().joinToString(" ") { normalize(it) }
        return q.split(' ').all { token -> haystack.contains(token) }
    }

    /** OCR often confuses these glyphs; normalize them before fuzzy matching. */
    fun normalizeOcr(input: String): String =
        normalize(input)
            .replace('0', 'o')
            .replace('1', 'l')
            .replace('5', 's')
            .replace(" ", "")

    /** Character-bigram Dice similarity (0..1) on normalized, space-free text. */
    fun similarity(a: String, b: String): Double {
        val x = normalize(a).replace(" ", "")
        val y = normalize(b).replace(" ", "")
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        if (x.length < 2 || y.length < 2) return 0.0
        fun grams(s: String): Map<String, Int> =
            (0 until s.length - 1).groupingBy { s.substring(it, it + 2) }.eachCount()
        val gx = grams(x)
        val gy = grams(y)
        var overlap = 0
        for ((gram, count) in gx) overlap += minOf(count, gy[gram] ?: 0)
        return 2.0 * overlap / ((x.length - 1) + (y.length - 1))
    }

    /** Fraction of the tokens of [name] that also appear in [haystack] (0..1). */
    fun tokenCoverage(name: String, haystack: String): Double {
        val tokens = normalize(name).split(' ').filter { it.length >= 2 }
        if (tokens.isEmpty()) return 0.0
        val hay = normalize(haystack).split(' ').toSet()
        return tokens.count { hay.contains(it) }.toDouble() / tokens.size
    }
}
