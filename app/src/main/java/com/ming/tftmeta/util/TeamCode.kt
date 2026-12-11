package com.ming.tftmeta.util

/**
 * Parser for the in-game Team Planner code, e.g.
 * `02 0b2 0c5 ... TFTSet19` (version + 10 slots + set id).
 */
object TeamCode {

    data class Parsed(val version: String, val championCodes: List<Int>, val setId: String?)

    fun parse(raw: String): Parsed? {
        val code = raw.filterNot { it.isWhitespace() }
        if (code.length < 6) return null
        val match = Regex("^(0[12])([0-9a-fA-F]+)(TFTSet\\d+)?$").find(code) ?: return null
        val version = match.groupValues[1]
        val hex = match.groupValues[2]
        val digits = if (version == "02") 3 else 2
        if (hex.length % digits != 0) return null
        val codes = hex.chunked(digits).map { it.toInt(16) }.filter { it > 0 }
        if (codes.isEmpty()) return null
        return Parsed(version, codes, match.groupValues[3].ifBlank { null })
    }
}
