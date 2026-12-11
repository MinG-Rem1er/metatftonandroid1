package com.ming.tftmeta.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AugmentMatcherTest {

    private val candidates = listOf(
        listOf("Khởi Động Nhanh", "Kick Start"),
        listOf("Đồng Minh Của Bụt", "Caretaker's Ally"),
        listOf("Vận Mệnh Bạc", "Silver Destiny"),
        listOf("Vận Mệnh Bạc++", "Silver Destiny++"),
        listOf("Chờ Đợi Xứng Đáng II", "Worth the Wait II"),
        listOf("Mô Hình Đa Cấp Độ, Cấp 2", "Pyramid Scheme, Level 2")
    )

    @Test
    fun matchesNameInsideCardText() {
        val text = "Kick Start Gain a random 2-star 2-cost champion and I gold."
        assertEquals(0, AugmentMatcher.bestMatch(text, candidates)?.index)
    }

    @Test
    fun matchesVietnameseNameWithoutDiacritics() {
        val text = "Dong Minh Cua But Gain a random 2-cost champion now."
        assertEquals(1, AugmentMatcher.bestMatch(text, candidates)?.index)
    }

    @Test
    fun shortFragmentNeverMatchesLongerName() {
        // Regression: the ANR dialog's "Wait" button must not become "Worth the Wait II".
        assertNull(AugmentMatcher.bestMatch("Wait", candidates))
    }

    @Test
    fun exactVariantWinsOverPlusVariant() {
        val text = "Silver Destiny Gain a random Silver Augment and 2 gold."
        assertEquals(2, AugmentMatcher.bestMatch(text, candidates)?.index)
    }

    @Test
    fun plusVariantMatchesWhenWritten() {
        val text = "Silver Destiny++ Gain a random Silver Augment and 2 gold."
        assertEquals(3, AugmentMatcher.bestMatch(text, candidates)?.index)
    }

    @Test
    fun ignoresUnrelatedText() {
        assertNull(AugmentMatcher.bestMatch("TFT Meta Companion Patch 16.24.1", candidates))
    }
}
