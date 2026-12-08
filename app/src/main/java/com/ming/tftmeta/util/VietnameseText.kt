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
}
