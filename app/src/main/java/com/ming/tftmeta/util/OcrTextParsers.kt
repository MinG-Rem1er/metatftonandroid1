package com.ming.tftmeta.util

/**
 * Pure parsers for numbers the HUD shows (stage, gold, level, final placement).
 * Input is OCR text only, so every function is unit-testable without Android.
 */
object OcrTextParsers {

    private val STAGE = Regex("""\b([1-9])\s*-\s*([1-5])\b""")
    private val LEVEL_EN = Regex("""(?i)\b(?:lv\.?|level)\s*(\d{1,2})\b""")
    private val LEVEL_VI = Regex("""(?i)\b(?:cap|cup)\s*(\d{1,2})\b""")
    private val PLACED = Regex("""(?i)\bplaced\s*(?:#|no\.?)?\s*([1-8])\b""")
    private val ORDINAL = Regex("""(?i)\b([1-8])(?:st|nd|rd|th)\b""")
    private val HASH_RANK = Regex("""#\s*([1-8])\b""")

    /** "2-4" / "4-2" style stage label from HUD text, or null. */
    fun stage(texts: List<String>): String? =
        texts.firstNotNullOfOrNull { STAGE.find(it)?.let { m -> "${m.groupValues[1]}-${m.groupValues[2]}" } }

    /** Player level from "Lv. 7" / "Level 8" / "cấp 8" text, 1..10. */
    fun level(texts: List<String>): Int? {
        for (rx in listOf(LEVEL_EN, LEVEL_VI)) {
            for (t in texts) {
                val v = rx.find(t)?.groupValues?.get(1)?.toIntOrNull()
                if (v != null && v in 1..10) return v
            }
        }
        return null
    }

    /**
     * Gold from numeric-only OCR lines found inside the gold HUD zone.
     * The gold counter is the largest pure number there; small digits are item counts.
     */
    fun gold(zoneTexts: List<String>): Int? =
        zoneTexts.mapNotNull { raw ->
            val cleaned = raw.replace(",", "").replace(".", "").trim()
            cleaned.toIntOrNull()?.takeIf { it in 0..999 }
        }.maxOrNull()

    /** 1..8 final placement from the end-of-game screen text, or null. */
    fun endPlacement(texts: List<String>): Int? {
        val joined = texts.joinToString(" ").lowercase()
        if ("victory" in joined || "chien thang" in joined) return 1
        PLACED.find(joined)?.let { it.groupValues[1].toIntOrNull()?.let { v -> return v } }
        ORDINAL.find(joined)?.let { it.groupValues[1].toIntOrNull()?.let { v -> return v } }
        if ("taken down" in joined || "bi tru" in joined) {
            HASH_RANK.find(joined)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        }
        return null
    }

    /** Carousel rounds are the "x-4" rounds from stage 2 onward (2-4, 3-4, 4-4, ...). */
    fun isCarouselRound(stage: String?): Boolean {
        val s = stage ?: return false
        val parts = s.split("-")
        return parts.size == 2 && parts[1] == "4" && (parts[0].toIntOrNull() ?: 0) >= 2
    }

    /** One-line economy/carousel advice composed from whatever the HUD gave us. */
    fun economyHint(gold: Int?, level: Int?, stage: String?, carouselPriority: List<String>): String {
        val parts = mutableListOf<String>()
        if (gold != null) parts += "Vàng ~$gold"
        if (level != null) parts += "Cấp $level"
        if (stage != null) parts += "Vòng $stage"
        when {
            gold != null && gold >= 50 -> parts += "Giữ mốc 50+ vàng ăn lãi"
            gold != null && gold >= 40 -> parts += "Sắp mốc lãi 50"
            level != null && level < 8 && stage == "3-2" -> parts += "Chuẩn bị lên 8 ở 4-2 nếu khỏe"
            level != null && level >= 8 -> parts += "Cấp 8: roll tìm chủ lực 4 vàng"
        }
        if (isCarouselRound(stage) && carouselPriority.isNotEmpty()) {
            parts += "Đi chợ ưu tiên: ${carouselPriority.joinToString(" > ")}"
        }
        return parts.joinToString(" • ")
    }
}
