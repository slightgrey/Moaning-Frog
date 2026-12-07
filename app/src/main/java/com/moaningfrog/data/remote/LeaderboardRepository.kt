package com.moaningfrog.data.remote

import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class LeaderboardEntry(
    val rank: Int,
    val uid: String,
    val nickname: String,
    val best: Int,
    val level: Int,
    /** The player's tadpole look ([com.moaningfrog.game.Skin] id); null on older scores. */
    val skin: String? = null,
)

/** A player's rank on the Global and This week boards; null where they have no score there. */
data class WorldStanding(val global: Int?, val week: Int?)

/** null = loading; otherwise the top entries plus my own entry (which may be outside the top). */
data class Board(val top: List<LeaderboardEntry>, val me: LeaderboardEntry?, val error: String? = null)

sealed interface SubmitResult {
    /**
     * On the server. Ranks on the boards just posted to (the world's, or one group's): all-time
     * and this week. Null when not posted or not counted.
     */
    data class Synced(val allTimeRank: Int?, val weekRank: Int?) : SubmitResult
    /** Queued in Firestore's offline cache; it syncs when the phone is back online. */
    data object SavedOffline : SubmitResult
    data object NotSignedIn : SubmitResult
}

class LeaderboardRepository(private val db: FirebaseFirestore, private val auth: AuthManager) {

    private fun group(code: String) = db.collection(GroupRepository.GROUPS).document(code)

    private fun groupScores(code: String) = group(code).collection(SCORES)

    private fun groupWeekly(code: String, week: Long) =
        group(code).collection(WEEKLY).document(week.toString()).collection(SCORES)

    private val globalScores get() = db.collection(GLOBAL_SCORES)

    private fun weeklyScores(week: Long) = db.collection(WEEKLY_SCORES).document(week.toString()).collection(SCORES)

    /** Posts a home run to the world boards: Global when [allTime], This week when [week] is set. */
    suspend fun submitWorld(nickname: String, score: Int, level: Int, skin: String, allTime: Boolean, week: Long?): SubmitResult =
        submit(nickname, score, level, skin, globalScores.takeIf { allTime }, week?.let { weeklyScores(it) })

    /** Posts a run played on group [code] to that group's boards only. */
    suspend fun submitGroup(code: String, nickname: String, score: Int, level: Int, skin: String, allTime: Boolean, week: Long?): SubmitResult =
        submit(nickname, score, level, skin, groupScores(code).takeIf { allTime }, week?.let { groupWeekly(code, it) })

    /**
     * Posts a run to an [allTime] board and/or a [weekly] board. Each board keeps one doc per
     * player holding their best; a doc is only written when the score beats it (or matches it,
     * to refresh a changed nickname or skin). Never blocks the game on the network.
     */
    private suspend fun submit(
        nickname: String,
        score: Int,
        level: Int,
        skin: String,
        allTime: CollectionReference?,
        weekly: CollectionReference?,
    ): SubmitResult {
        val uid = auth.ensureSignedIn() ?: return SubmitResult.NotSignedIn
        val writes = listOfNotNull(allTime, weekly).mapNotNull { board ->
            val ref = board.document(uid)
            val stored = storedBest(ref)
            if (stored != null && score < stored) return@mapNotNull null
            ref.set(
                hashMapOf<String, Any>(
                    "nickname" to nickname,
                    "best" to score,
                    "level" to level,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "skin" to skin,
                ),
            )
        }
        // Firestore applies the writes locally at once and queues them while offline.
        val synced = withTimeoutOrNull(SYNC_TIMEOUT_MS) {
            runCatching { writes.forEach { it.await() } }.isSuccess
        } ?: false
        if (!synced) return SubmitResult.SavedOffline
        return coroutineScope {
            val allTimeRank = async { allTime?.let { rankOf(it, score) } }
            val weekRank = async { weekly?.let { rankOf(it, score) } }
            SubmitResult.Synced(allTimeRank.await(), weekRank.await())
        }
    }

    /** My entries on group [code]'s boards (all-time, [week]) as (best, level) pairs; null where none or unreadable. */
    suspend fun ownGroupBests(code: String, week: Long): Pair<Pair<Int, Int>?, Pair<Int, Int>?> {
        val uid = auth.ensureSignedIn() ?: return null to null
        suspend fun read(board: CollectionReference): Pair<Int, Int>? = withTimeoutOrNull(3_000) {
            runCatching {
                val d = board.document(uid).get().await()
                d.getLong("best")?.toInt()?.let { it to (d.getLong("level")?.toInt() ?: 1) }
            }.getOrNull()
        }
        return read(groupScores(code)) to read(groupWeekly(code, week))
    }

    /** Takes this player's entries off group [code]'s boards (all-time and [week]): leaving it. */
    suspend fun leaveGroup(code: String, week: Long) {
        val uid = auth.ensureSignedIn() ?: return
        // Deletes are queued while offline and go through later.
        withTimeoutOrNull(SYNC_TIMEOUT_MS) {
            runCatching {
                listOf(groupScores(code).document(uid).delete(), groupWeekly(code, week).document(uid).delete()).forEach { it.await() }
            }
        }
    }

    /** Where player [uid] stands on the world boards: all-time and in [week]. Null where they have no score. */
    suspend fun worldStanding(uid: String, week: Long): WorldStanding = coroutineScope {
        suspend fun rankIn(board: CollectionReference): Int? {
            val best = storedBest(board.document(uid)) ?: return null
            return rankOf(board, best)
        }
        val global = async { rankIn(globalScores) }
        val weekly = async { rankIn(weeklyScores(week)) }
        WorldStanding(global.await(), weekly.await())
    }

    fun observeGroup(code: String, limit: Long = TOP_N): Flow<Board> = observe(groupScores(code), limit)

    fun observeGroupWeekly(code: String, week: Long, limit: Long = TOP_N): Flow<Board> = observe(groupWeekly(code, week), limit)

    fun observeGlobal(limit: Long = TOP_N): Flow<Board> = observe(globalScores, limit)

    /** This week's best runs, everyone's. */
    fun observeWeekly(week: Long, limit: Long = TOP_N): Flow<Board> = observe(weeklyScores(week), limit)

    private suspend fun storedBest(ref: DocumentReference): Int? =
        withTimeoutOrNull(3_000) { runCatching { ref.get().await().getLong("best")?.toInt() }.getOrNull() }

    private suspend fun rankOf(scores: Query, best: Int): Int? =
        withTimeoutOrNull(4_000) {
            runCatching {
                scores.whereGreaterThan("best", best).count().get(AggregateSource.SERVER).await().count.toInt() + 1
            }.getOrNull()
        }

    /** Live top-N list of [board] plus my own row, updated in real time as the group plays. */
    private fun observe(board: CollectionReference, limit: Long): Flow<Board> = callbackFlow {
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

        val topReg = board.orderBy("best", Query.Direction.DESCENDING).limit(limit)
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
                        skin = d.getString("skin"),
                    )
                }
                gotTop = true
                emit()
            }
        val meReg = board.document(uid).addSnapshotListener { d, _ ->
            mine = if (d != null && d.exists()) {
                LeaderboardEntry(
                    rank = 0, // filled in below when outside the top list
                    uid = uid,
                    nickname = d.getString("nickname") ?: "?",
                    best = d.getLong("best")?.toInt() ?: 0,
                    level = d.getLong("level")?.toInt() ?: 1,
                    skin = d.getString("skin"),
                )
            } else null
            emit()
            // My rank when I'm not in the top list.
            val m = mine
            if (m != null && top.none { it.uid == uid }) {
                board.whereGreaterThan("best", m.best).count().get(AggregateSource.SERVER)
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
        const val WEEKLY_SCORES = "weeklyScores"
        const val WEEKLY = "weekly"
        const val TOP_N = 50L
        const val SYNC_TIMEOUT_MS = 5_000L
    }
}
