package com.ming.tftmeta.util

import com.ming.tftmeta.model.CompTier
import com.ming.tftmeta.model.TeamComp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaDiffCalculatorTest {

    private fun comp(id: String, name: String, tier: CompTier) =
        TeamComp(id = id, name = name, tier = tier, playstyle = "Fast 8",
            top4Rate = 0.0, winRate = 0.0, avgPlace = 4.0)

    @Test
    fun reportsTierMoves() {
        val old = listOf(comp("a", "Đội A", CompTier.B))
        val new = listOf(comp("a", "Đội A", CompTier.S))
        assertEquals(listOf("Đội A: B → S"), MetaDiffCalculator.changes(old, new))
    }

    @Test
    fun reportsAddedAndRemovedComps() {
        val old = listOf(comp("a", "Đội A", CompTier.A), comp("b", "Đội B", CompTier.B))
        val new = listOf(comp("a", "Đội A", CompTier.A), comp("c", "Đội C", CompTier.A))
        val changes = MetaDiffCalculator.changes(old, new)
        assertTrue(changes.contains("+1 đội hình mới"))
        assertTrue(changes.contains("-1 đội hình cũ"))
    }

    @Test
    fun reportsNothingWhenUnchanged() {
        val comps = listOf(comp("a", "Đội A", CompTier.A))
        assertEquals(emptyList<String>(), MetaDiffCalculator.changes(comps, comps))
    }
}
