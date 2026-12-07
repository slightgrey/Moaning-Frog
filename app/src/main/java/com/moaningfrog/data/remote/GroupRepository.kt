package com.moaningfrog.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** A group as stored on the server. [mine]: this phone created it, so it can switch [isPrivate]. */
data class GroupInfo(val code: String, val name: String, val isPrivate: Boolean, val mine: Boolean) {
    /** Its name, or its code if the name isn't known yet. */
    val label: String get() = GroupName.display(name, code)
}

/** A player in a group. */
data class Member(val uid: String, val nickname: String)

class GroupRepository(private val db: FirebaseFirestore, private val auth: AuthManager) {

    sealed interface Result {
        data class Ok(val group: GroupInfo) : Result
        data object NotFound : Result
        data object InvalidCode : Result
        data class Failed(val message: String) : Result
    }

    private fun group(code: String) = db.collection(GROUPS).document(code)

    private fun DocumentSnapshot.toInfo(uid: String?) = GroupInfo(
        code = id,
        name = getString("name").orEmpty(),
        isPrivate = getBoolean(PRIVATE) == true,
        mine = uid != null && getString("createdBy") == uid,
    )

    /** Creates a group called [name] with a fresh code, and joins it as [nickname]. Needs a connection. */
    suspend fun createGroup(name: String, isPrivate: Boolean, nickname: String): Result {
        val groupName = GroupName.clean(name)
        if (!GroupName.isValid(groupName)) return Result.Failed("Give the group a name first.")
        val uid = auth.ensureSignedIn() ?: return Result.Failed("Can't reach the server. Check your connection.")
        return try {
            repeat(5) {
                val code = GroupCode.generate()
                val ref = group(code)
                if (!ref.get(Source.SERVER).await().exists()) {
                    ref.set(
                        mapOf(
                            "name" to groupName,
                            "createdBy" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            PRIVATE to isPrivate,
                        ),
                    ).await()
                    ensureMember(code, nickname)
                    return Result.Ok(GroupInfo(code, groupName, isPrivate, mine = true))
                }
            }
            Result.Failed("Couldn't find a free code. Try again.")
        } catch (e: Exception) {
            Result.Failed(e.message ?: "Couldn't create the group.")
        }
    }

    /** Checks the code exists on the server, then joins as [nickname]: the code is the key, even to a private group. */
    suspend fun joinGroup(rawCode: String, nickname: String): Result {
        val code = GroupCode.normalize(rawCode)
        if (!GroupCode.isValid(code)) return Result.InvalidCode
        val uid = auth.ensureSignedIn() ?: return Result.Failed("Can't reach the server. Check your connection.")
        return try {
            val doc = group(code).get(Source.SERVER).await()
            if (!doc.exists()) return Result.NotFound
            ensureMember(code, nickname)
            Result.Ok(doc.toInfo(uid))
        } catch (e: Exception) {
            Result.Failed(e.message ?: "Couldn't check the code.")
        }
    }

    /** The group as the server has it now, or null if it can't be read (offline, or the group is gone). */
    suspend fun fetch(code: String): GroupInfo? {
        val uid = auth.ensureSignedIn() ?: return null
        return try {
            group(code).get(Source.SERVER).await().takeIf { it.exists() }?.toInfo(uid)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Records this phone as a member of [code] called [nickname], or refreshes the nickname.
     * Members see the group's players and boards, even when it's private.
     */
    suspend fun ensureMember(code: String, nickname: String) {
        val uid = auth.ensureSignedIn() ?: return
        val ref = group(code).collection(MEMBERS).document(uid)
        val doc = ref.get(Source.SERVER).await()
        when {
            !doc.exists() -> ref.set(mapOf("joinedAt" to FieldValue.serverTimestamp(), "nickname" to nickname)).await()
            doc.getString("nickname") != nickname -> ref.update("nickname", nickname).await()
        }
    }

    /** Leaves group [code]: no longer a member. Queued while offline. */
    suspend fun leave(code: String) {
        val uid = auth.ensureSignedIn() ?: return
        withTimeoutOrNull(SERVER_TIMEOUT_MS) { runCatching { group(code).collection(MEMBERS).document(uid).delete().await() } }
    }

    /** The group's players, live, by name. Empty when they can't be read. */
    fun observeMembers(code: String): Flow<List<Member>> = callbackFlow {
        auth.ensureSignedIn()
        val reg = group(code).collection(MEMBERS).addSnapshotListener { snap, _ ->
            trySend(
                snap?.documents.orEmpty()
                    .map { Member(it.id, it.getString("nickname") ?: "?") }
                    .sortedBy { it.nickname.lowercase() },
            )
        }
        awaitClose { reg.remove() }
    }

    /** The creator makes their group private, or normal again. Returns false when it didn't work. */
    suspend fun setPrivate(code: String, isPrivate: Boolean): Boolean {
        auth.ensureSignedIn() ?: return false
        return runCatching {
            group(code).get(Source.SERVER).await() // fails at once when offline, so the change isn't left queued
            withTimeout(SERVER_TIMEOUT_MS) { group(code).update(PRIVATE, isPrivate).await() }
        }.isSuccess
    }

    companion object {
        const val GROUPS = "groups"
        const val MEMBERS = "members"
        const val PRIVATE = "private"
        private const val SERVER_TIMEOUT_MS = 8_000L
    }
}
