package com.moaningfrog.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.moaningfrog.data.remote.GroupInfo
import com.moaningfrog.data.remote.GroupName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Profile(
    val nickname: String = "",
    /** Every group this player is in, in the order they joined. A run counts in all of them. */
    val groups: List<GroupInfo> = emptyList(),
) {
    val hasNickname: Boolean get() = nickname.isNotBlank()
    val hasGroup: Boolean get() = groups.isNotEmpty()

    fun group(code: String): GroupInfo? = groups.firstOrNull { it.code == code }
}

class ProfileRepository(private val context: Context) {
    private val nicknameKey = stringPreferencesKey("nickname")
    private val groupsKey = stringPreferencesKey("groups")

    // Before 1.2 a player had one group.
    private val oldGroupKey = stringPreferencesKey("group_code")
    private val oldGroupNameKey = stringPreferencesKey("group_name")
    private val oldGroupPrivateKey = booleanPreferencesKey("group_private")
    private val oldGroupMineKey = booleanPreferencesKey("group_mine")

    val profile: Flow<Profile> = context.prefs.data.map { Profile(nickname = it[nicknameKey] ?: "", groups = groupsOf(it)) }

    private fun groupsOf(p: Preferences): List<GroupInfo> {
        p[groupsKey]?.let { return decodeGroups(it) }
        val old = p[oldGroupKey]?.takeIf { it.isNotBlank() } ?: return emptyList()
        return listOf(GroupInfo(old, p[oldGroupNameKey] ?: "", p[oldGroupPrivateKey] ?: false, p[oldGroupMineKey] ?: false))
    }

    private suspend fun editGroups(change: (List<GroupInfo>) -> List<GroupInfo>) = context.prefs.edit {
        it[groupsKey] = encodeGroups(change(groupsOf(it)))
        it.remove(oldGroupKey)
        it.remove(oldGroupNameKey)
        it.remove(oldGroupPrivateKey)
        it.remove(oldGroupMineKey)
    }

    suspend fun current(): Profile = profile.first()

    suspend fun setNickname(name: String) = context.prefs.edit { it[nicknameKey] = cleanNickname(name) }

    /** Joins [group], or refreshes it if this player is already in it. */
    suspend fun addGroup(group: GroupInfo) = editGroups { groups ->
        if (groups.any { it.code == group.code }) groups.map { if (it.code == group.code) group else it } else groups + group
    }

    /** Updates a group from the server, unless the player left it meanwhile. */
    suspend fun updateGroup(group: GroupInfo) = editGroups { groups -> groups.map { if (it.code == group.code) group else it } }

    suspend fun removeGroup(code: String) = editGroups { groups -> groups.filterNot { it.code == code } }

    companion object {
        const val MIN_NICKNAME = 2
        const val MAX_NICKNAME = 16

        fun cleanNickname(name: String): String =
            name.trim().replace(Regex("""\s+"""), " ").take(MAX_NICKNAME)

        fun isValidNickname(name: String): Boolean = cleanNickname(name).length >= MIN_NICKNAME

        /** One group per line: code, private, mine, name. Clean names never hold tabs or newlines. */
        fun encodeGroups(groups: List<GroupInfo>): String = groups.joinToString("\n") {
            listOf(it.code, if (it.isPrivate) "1" else "0", if (it.mine) "1" else "0", GroupName.clean(it.name)).joinToString("\t")
        }

        fun decodeGroups(text: String): List<GroupInfo> = text.lines().mapNotNull { line ->
            val f = line.split('\t')
            if (f.size < 4 || f[0].isBlank()) null else GroupInfo(f[0], f[3], f[1] == "1", f[2] == "1")
        }
    }
}
