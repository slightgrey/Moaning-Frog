package com.moaningfrog.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Profile(val nickname: String = "", val groupCode: String = "") {
    val hasNickname: Boolean get() = nickname.isNotBlank()
    val hasGroup: Boolean get() = groupCode.isNotBlank()
}

class ProfileRepository(private val context: Context) {
    private val nicknameKey = stringPreferencesKey("nickname")
    private val groupKey = stringPreferencesKey("group_code")

    val profile: Flow<Profile> = context.prefs.data.map {
        Profile(nickname = it[nicknameKey] ?: "", groupCode = it[groupKey] ?: "")
    }

    suspend fun current(): Profile = profile.first()

    suspend fun setNickname(name: String) = context.prefs.edit { it[nicknameKey] = cleanNickname(name) }

    suspend fun setGroupCode(code: String) = context.prefs.edit {
        if (code.isBlank()) it.remove(groupKey) else it[groupKey] = code
    }

    companion object {
        const val MIN_NICKNAME = 2
        const val MAX_NICKNAME = 16

        fun cleanNickname(name: String): String =
            name.trim().replace(Regex("""\s+"""), " ").take(MAX_NICKNAME)

        fun isValidNickname(name: String): Boolean = cleanNickname(name).length >= MIN_NICKNAME
    }
}
