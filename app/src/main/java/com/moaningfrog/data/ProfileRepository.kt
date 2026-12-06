package com.moaningfrog.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moaningfrog.data.remote.GroupName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Profile(val nickname: String = "", val groupCode: String = "", val groupName: String = "") {
    val hasNickname: Boolean get() = nickname.isNotBlank()
    val hasGroup: Boolean get() = groupCode.isNotBlank()

    /** The group's name, or its code if the name isn't known yet. */
    val groupLabel: String get() = GroupName.display(groupName, groupCode)
}

class ProfileRepository(private val context: Context) {
    private val nicknameKey = stringPreferencesKey("nickname")
    private val groupKey = stringPreferencesKey("group_code")
    private val groupNameKey = stringPreferencesKey("group_name")

    val profile: Flow<Profile> = context.prefs.data.map {
        Profile(nickname = it[nicknameKey] ?: "", groupCode = it[groupKey] ?: "", groupName = it[groupNameKey] ?: "")
    }

    suspend fun current(): Profile = profile.first()

    suspend fun setNickname(name: String) = context.prefs.edit { it[nicknameKey] = cleanNickname(name) }

    /** Joins group [code] called [name]; a blank code leaves the group. */
    suspend fun setGroup(code: String, name: String = "") = context.prefs.edit {
        if (code.isBlank()) {
            it.remove(groupKey)
            it.remove(groupNameKey)
        } else {
            it[groupKey] = code
            it[groupNameKey] = GroupName.clean(name)
        }
    }

    /** Fills in the name of the current group, unless the player switched groups meanwhile. */
    suspend fun setGroupNameFor(code: String, name: String) = context.prefs.edit {
        if (it[groupKey] == code) it[groupNameKey] = GroupName.clean(name)
    }

    companion object {
        const val MIN_NICKNAME = 2
        const val MAX_NICKNAME = 16

        fun cleanNickname(name: String): String =
            name.trim().replace(Regex("""\s+"""), " ").take(MAX_NICKNAME)

        fun isValidNickname(name: String): Boolean = cleanNickname(name).length >= MIN_NICKNAME
    }
}
