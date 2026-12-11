package com.ming.tftmeta.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopPairCalculatorTest {

    @Test fun ownedPlusShopClosesGap() {
        val hints = ShopPairCalculator.hints(listOf("A", "B", "A"), mapOf("A" to 1, "C" to 2))
        assertEquals(1, hints.size)
        assertEquals(ShopPairHint("A", 2, 1), hints[0])
        assertEquals(0, hints[0].remainingToTwoStar)
    }

    @Test fun doubleInShopWithoutOwnedStillSurfaces() {
        val hints = ShopPairCalculator.hints(listOf("X", "X", "Y"), emptyMap())
        assertEquals(listOf("X"), hints.map { it.championId })
        assertEquals(1, hints[0].remainingToTwoStar)
    }

    @Test fun singleShopCopyYouDoNotOwnIsIgnored() {
        assertTrue(ShopPairCalculator.hints(listOf("Y"), mapOf("Z" to 1)).isEmpty())
    }

    @Test fun sortedByTotalCopiesDescAndCappedAtThree() {
        val shop = listOf("A", "A", "B", "B", "B", "C", "C", "D", "D")
        val hints = ShopPairCalculator.hints(shop, mapOf("A" to 1))
        assertEquals(listOf("A", "B", "C"), hints.map { it.championId })
    }
}
