package com.moaningfrog.data

import com.moaningfrog.data.remote.GroupInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileGroupsTest {
    @Test
    fun groupsSurviveSavingAndLoading() {
        val groups = listOf(
            GroupInfo("Q36JQ7", "Layte Fam", isPrivate = false, mine = false),
            GroupInfo("FXA3GA", "Friday  Karaoke\tCrew", isPrivate = true, mine = true),
            GroupInfo("ABC234", "", isPrivate = false, mine = true),
        )
        val loaded = ProfileRepository.decodeGroups(ProfileRepository.encodeGroups(groups))
        assertEquals(listOf("Q36JQ7", "FXA3GA", "ABC234"), loaded.map { it.code })
        assertEquals("Friday Karaoke Crew", loaded[1].name) // cleaned, so no tab breaks the line
        assertEquals(listOf(false, true, false), loaded.map { it.isPrivate })
        assertEquals(listOf(false, true, true), loaded.map { it.mine })
        assertEquals("ABC234", loaded[2].label) // no name yet: the code stands in
    }

    @Test
    fun noGroupsAndBrokenLinesLoadAsNothing() {
        assertEquals(emptyList<GroupInfo>(), ProfileRepository.decodeGroups(ProfileRepository.encodeGroups(emptyList())))
        assertEquals(emptyList<GroupInfo>(), ProfileRepository.decodeGroups("garbage\n\t1\t1\tname"))
    }
}
