package com.moaningfrog.data.remote

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

class GroupRepository(private val db: FirebaseFirestore, private val auth: AuthManager) {

    sealed interface Result {
        data class Ok(val code: String, val name: String) : Result
        data object NotFound : Result
        data object InvalidCode : Result
        data class Failed(val message: String) : Result
    }

    /** Creates a group called [name] with a fresh code. Needs a connection. */
    suspend fun createGroup(name: String): Result {
        val groupName = GroupName.clean(name)
        if (!GroupName.isValid(groupName)) return Result.Failed("Give the group a name first.")
        val uid = auth.ensureSignedIn() ?: return Result.Failed("Can't reach the server. Check your connection.")
        return try {
            repeat(5) {
                val code = GroupCode.generate()
                val ref = db.collection(GROUPS).document(code)
                if (!ref.get(Source.SERVER).await().exists()) {
                    ref.set(
                        mapOf(
                            "name" to groupName,
                            "createdBy" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    ).await()
                    return Result.Ok(code, groupName)
                }
            }
            Result.Failed("Couldn't find a free code. Try again.")
        } catch (e: Exception) {
            Result.Failed(e.message ?: "Couldn't create the group.")
        }
    }

    /** Checks the code exists on the server before the player joins it. */
    suspend fun joinGroup(rawCode: String): Result {
        val code = GroupCode.normalize(rawCode)
        if (!GroupCode.isValid(code)) return Result.InvalidCode
        auth.ensureSignedIn() ?: return Result.Failed("Can't reach the server. Check your connection.")
        return try {
            val doc = db.collection(GROUPS).document(code).get(Source.SERVER).await()
            if (doc.exists()) Result.Ok(code, doc.getString("name").orEmpty()) else Result.NotFound
        } catch (e: Exception) {
            Result.Failed(e.message ?: "Couldn't check the code.")
        }
    }

    /** The group's name, or null if it can't be read (offline, or the group is gone). */
    suspend fun fetchName(code: String): String? {
        auth.ensureSignedIn() ?: return null
        return try {
            db.collection(GROUPS).document(code).get().await().getString("name")
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val GROUPS = "groups"
    }
}
