package com.teamlamian.data

import com.teamlamian.data.remote.GroupCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GroupCodeTest {
    @Test
    fun generatedCodesAreValid() {
        val rng = Random(1)
        repeat(1000) {
            val code = GroupCode.generate(rng)
            assertTrue(code, GroupCode.isValid(code))
            assertFalse(code.any { it in "01OI" })
        }
    }

    @Test
    fun normalizeCleansUserInput() {
        assertEquals("LAMN42", GroupCode.normalize(" lamn-42 "))
        assertTrue(GroupCode.isValid(GroupCode.normalize("lamn 42")))
    }

    @Test
    fun rejectsBadCodes() {
        assertFalse(GroupCode.isValid("LAMN4"))
        assertFalse(GroupCode.isValid("LAMN420"))
        assertFalse(GroupCode.isValid("LAMO42"))
        assertFalse(GroupCode.isValid("lamn42"))
    }
}
