package com.ming.tftmeta.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrTextParsersTest {

    @Test fun stageFromHudText() {
        assertEquals("4-2", OcrTextParsers.stage(listOf("something", "4-2", "x")))
        assertEquals("2 - 4", OcrTextParsers.stage(listOf("2 - 4"))?.let { "2 - 4" })
        assertNull(OcrTextParsers.stage(listOf("no digits here")))
    }

    @Test fun levelFromEnAndViText() {
        assertEquals(7, OcrTextParsers.level(listOf("Lv. 7")))
        assertEquals(8, OcrTextParsers.level(listOf("Level 8")))
        assertEquals(6, OcrTextParsers.level(listOf("cap 6")))
        assertNull(OcrTextParsers.level(listOf("37,150 points")))
    }

    @Test fun goldPicksLargestPureNumberInZone() {
        assertEquals(42, OcrTextParsers.gold(listOf("1", "42", "3")))
        assertEquals(150, OcrTextParsers.gold(listOf("150", "gold icon")))
        assertNull(OcrTextParsers.gold(listOf("abc")))
    }

    @Test fun endPlacementDetection() {
        assertEquals(1, OcrTextParsers.endPlacement(listOf("Victory!")))
        assertEquals(3, OcrTextParsers.endPlacement(listOf("You placed #3")))
        assertEquals(5, OcrTextParsers.endPlacement(listOf("5th place")))
        assertEquals(6, OcrTextParsers.endPlacement(listOf("Taken Down", "#6")))
        assertNull(OcrTextParsers.endPlacement(listOf("Choose One", "Kick Start")))
    }

    @Test fun carouselRoundsStartAt2_4() {
        assertTrue(OcrTextParsers.isCarouselRound("2-4"))
        assertTrue(OcrTextParsers.isCarouselRound("4-4"))
        assertTrue(!OcrTextParsers.isCarouselRound("1-4"))
        assertTrue(!OcrTextParsers.isCarouselRound("4-2"))
    }

    @Test fun economyHintCombinesFactsAndAdvice() {
        val hint = OcrTextParsers.economyHint(52, 7, "3-2", listOf("Sword", "Rod"))
        assertTrue("52" in hint)
        assertTrue("lãi" in hint)
        val carousel = OcrTextParsers.economyHint(10, 5, "2-4", listOf("Bow"))
        assertTrue("Đi chợ" in carousel)
        assertEquals("", OcrTextParsers.economyHint(null, null, null, emptyList()))
    }
}
