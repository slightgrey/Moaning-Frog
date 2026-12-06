package com.moaningfrog.data.remote

import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class LeaderboardEntry(
    val rank: Int,
    val uid: String,
    val nickname: String,
    val best: Int,
    val level: Int,
    val groupCode: String? = null,
    /** The player's tadpole look ([com.moaningfrog.game.Skin] id); null on older scores. */
    val skin: String? = null,
)

/** null = loading; otherwise the top entries plus my own entry (which may be outside the top). */
data class Board(val top: List<LeaderboardEntry>, val me: LeaderboardEntry?, val error: String? = null)

sealed interface SubmitResult {
    /** On the server. Ranks are null when they couldn't be counted. */
    data class Synced(val groupRank: Int?, val globalRank: Int?) : SubmitResult
    /** Queued in Firestore's offline cache; it syncs when the phone is back online. */
    data object SavedOffline : SubmitResult
    data object NotSignedIn : SubmitResult
}

class LeaderboardRepository(private val db: FirebaseFirestore, private val auth: AuthManager) {

    private fun groupScores(code: String) =
        db.collection(GroupRepository.GROUPS).document(code).collection(SCORES)

    private val globalScores get() = db.collection(GLOBAL_SCORES)

    /**
     * Writes the player's best run to the group board and the global board. Each board keeps
     * one doc per player holding their best; a doc is only written when the new score beats it
     * (or matches it, to refresh a changed nickname). Never blocks the game on the network.
     */
    suspend fun submitBest(nickname: String, groupCode: String?, best: Int, level: Int, skin: String): SubmitResult {
        val uid = auth.ensureSignedIn() ?: return SubmitResult.NotSignedIn
        val targets = buildList {
            if (!groupCode.isNullOrBlank()) add(groupScores(groupCode).document(uid) to false)
            add(globalScores.document(uid) to true)
        }
        val writes = targets.mapNotNull { (ref, isGlobal) ->
            val stored = storedBest(ref)
            if (stored != null && best < stored) return@mapNotNull null
            val data = hashMapOf<String, Any>(
                "nickname" to nickname,
                "best" to best,
                "level" to level,
                "updatedAt" to FieldValue.serverTimestamp(),
                "skin" to skin,
            )
            if (isGlobal) data["groupCode"] = groupCode ?: ""
            ref.set(data)
        }
        // Firestore applies the writes locally at once and queues them while offline.
        val synced = withTimeoutOrNull(SYNC_TIMEOUT_MS) {
            runCatching { writes.forEach { it.await() } }.isSuccess
        } ?: false
        if (!synced) return SubmitResult.SavedOffline
        return coroutineScope {
            val groupRank = async { if (groupCode.isNullOrBlank()) null else rankOf(groupScores(groupCode), best) }
            val globalRank = async { rankOf(globalScores, best) }
            val (g, gl) = listOf(groupRank, globalRank).awaitAll()
            SubmitResult.Synced(g, gl)
        }
    }

    fun observeGroup(code: String, limit: Long = TOP_N): Flow<Board> = observe(groupScores(code), limit)

    fun observeGlobal(limit: Long = TOP_N): Flow<Board> = observe(globalScores, limit)

    private suspend fun storedBest(ref: DocumentReference): Int? =
        withTimeoutOrNull(3_000) { runCatching { ref.get().await().getLong("best")?.toInt() }.getOrNull() }

    private suspend fun rankOf(scores: com.google.firebase.firestore.CollectionReference, best: Int): Int? =
        withTimeoutOrNull(4_000) {
            runCatching {
                scores.whereGreaterThan("best", best).count().get(AggregateSource.SERVER).await().count.toInt() + 1
            }.getOrNull()
        }

    /** Live top-N list plus my own row, updated in real time as the group plays. */
    private fun observe(scores: com.google.firebase.firestore.CollectionReference, limit: Long): Flow<Board> = callbackFlow {
        val uid = auth.ensureSignedIn()
        if (uid == null) {
            trySend(Board(emptyList(), null, error = "Can't reach the server. Check your connection."))
            awaitClose { }
            return@callbackFlow
        }
        var top: List<LeaderboardEntry> = emptyList()
        var mine: LeaderboardEntry? = null
        var gotTop = false
        fun emit() {
            if (!gotTop) return
            val meInTop = top.firstOrNull { it.uid == uid }
            trySend(Board(top, meInTop ?: mine))
        }

        val topReg = scores.orderBy("best", Query.Direction.DESCENDING).limit(limit)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(Board(top, mine, error = err.message))
                    return@addSnapshotListener
                }
                top = snap?.documents.orEmpty().mapIndexed { i, d ->
                    LeaderboardEntry(
                        rank = i + 1,
                        uid = d.id,
                        nickname = d.getString("nickname") ?: "?",
                        best = d.getLong("best")?.toInt() ?: 0,
                        level = d.getLong("level")?.toInt() ?: 1,
                        groupCode = d.getString("groupCode"),
                        skin = d.getString("skin"),
                    )
                }
                gotTop = true
                emit()
            }
        val meReg = scores.document(uid).addSnapshotListener { d, _ ->
            mine = if (d != null && d.exists()) {
                LeaderboardEntry(
                    rank = 0, // filled in below when outside the top list
                    uid = uid,
                    nickname = d.getString("nickname") ?: "?",
                    best = d.getLong("best")?.toInt() ?: 0,
                    level = d.getLong("level")?.toInt() ?: 1,
                    groupCode = d.getString("groupCode"),
                    skin = d.getString("skin"),
                )
            } else null
            emit()
            // My rank when I'm not in the top list.
            val m = mine
            if (m != null && top.none { it.uid == uid }) {
                scores.whereGreaterThan("best", m.best).count().get(AggregateSource.SERVER)
                    .addOnSuccessListener { c ->
                        mine = m.copy(rank = c.count.toInt() + 1)
                        emit()
                    }
            }
        }
        awaitClose {
            topReg.remove()
            meReg.remove()
        }
    }

    companion object {
        const val SCORES = "scores"
        const val GLOBAL_SCORES = "globalScores"
        const val TOP_N = 50L
        const val SYNC_TIMEOUT_MS = 5_000L
    }
}
