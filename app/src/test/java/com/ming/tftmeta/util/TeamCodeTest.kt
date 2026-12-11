package com.ming.tftmeta.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TeamCodeTest {

    @Test
    fun parsesThreeDigitCode() {
        val code = "02" + "00a" + "00b" + "00c" + "000".repeat(7) + "TFTSet19"
        val parsed = TeamCode.parse(code)
        assertEquals("02", parsed?.version)
        assertEquals("TFTSet19", parsed?.setId)
        assertEquals(listOf(0x00a, 0x00b, 0x00c), parsed?.championCodes)
    }

    @Test
    fun acceptsSpacesAndUppercase() {
        val code = "02 00A 00B " + "000 ".repeat(8) + "TFTSet19"
        val parsed = TeamCode.parse(code)
        assertEquals(listOf(0x00a, 0x00b), parsed?.championCodes)
    }

    @Test
    fun parsesTwoDigitCode() {
        val code = "01" + "0a" + "0b" + "00".repeat(8) + "TFTSet19"
        val parsed = TeamCode.parse(code)
        assertEquals("01", parsed?.version)
        assertEquals(listOf(0x0a, 0x0b), parsed?.championCodes)
    }

    @Test
    fun rejectsGarbage() {
        assertNull(TeamCode.parse("hello"))
        assertNull(TeamCode.parse("02zzz"))
        assertNull(TeamCode.parse(""))
    }
}
