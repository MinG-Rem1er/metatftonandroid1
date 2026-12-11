package com.ming.tftmeta.util

import org.junit.Assert.assertEquals
import org.junit.Test

class VietnameseTextTest {

    @Test
    fun normalizeStripsVietnameseDiacritics() {
        assertEquals("dong minh cua but", VietnameseText.normalize("Đồng Minh Của Bụt"))
    }

    @Test
    fun normalizeKeepsWordsApart() {
        assertEquals("nang tam uy luc", VietnameseText.normalize("Nâng Tầm Uy Lực!"))
    }

    @Test
    fun similarityIsOneForSameTextIgnoringCase() {
        assertEquals(1.0, VietnameseText.similarity("Kick Start", "kick start"), 0.0001)
    }

    @Test
    fun tokenCoverageCountsNameTokens() {
        val haystack = "Kick Start Gain a random 2-star champion"
        assertEquals(1.0, VietnameseText.tokenCoverage("Kick Start", haystack), 0.0001)
        assertEquals(0.5, VietnameseText.tokenCoverage("Kick Shield", haystack), 0.0001)
    }
}
