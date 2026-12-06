package com.moaningfrog.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupNameTest {
    @Test
    fun cleanTrimsAndCollapsesSpaces() {
        assertEquals("Friday Karaoke Crew", GroupName.clean("  Friday   Karaoke\tCrew "))
    }

    @Test
    fun cleanCapsTheLengthWithoutATrailingSpace() {
        val long = "The Very Long Group Name Of Doom"
        val cleaned = GroupName.clean(long)
        assertTrue(cleaned.length <= GroupName.MAX)
        assertEquals(cleaned.trim(), cleaned)
    }

    @Test
    fun namesNeedTwoRealCharacters() {
        assertFalse(GroupName.isValid(""))
        assertFalse(GroupName.isValid("   "))
        assertFalse(GroupName.isValid(" a "))
        assertTrue(GroupName.isValid("Us"))
    }

    @Test
    fun displayFallsBackToTheCode() {
        assertEquals("Crew", GroupName.display("Crew", "RBBT42"))
        assertEquals("RBBT42", GroupName.display("", "RBBT42"))
    }
}
