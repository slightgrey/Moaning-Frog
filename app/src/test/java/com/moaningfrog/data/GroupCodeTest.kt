package com.moaningfrog.data

import com.moaningfrog.data.remote.GroupCode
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
        assertEquals("RBBT42", GroupCode.normalize(" rbbt-42 "))
        assertTrue(GroupCode.isValid(GroupCode.normalize("rbbt 42")))
    }

    @Test
    fun rejectsBadCodes() {
        assertFalse(GroupCode.isValid("RBBT4"))
        assertFalse(GroupCode.isValid("RBBT420"))
        assertFalse(GroupCode.isValid("LAMO42"))
        assertFalse(GroupCode.isValid("rbbt42"))
    }
}
