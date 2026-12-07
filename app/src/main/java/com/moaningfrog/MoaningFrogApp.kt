package com.moaningfrog

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.moaningfrog.data.ProfileRepository
import com.moaningfrog.data.SettingsRepository
import com.moaningfrog.data.remote.AuthManager
import com.moaningfrog.data.remote.GroupInfo
import com.moaningfrog.data.remote.GroupRepository
import com.moaningfrog.data.remote.LeaderboardRepository
import com.moaningfrog.data.remote.SubmitResult
import com.moaningfrog.data.remote.WeekId
import com.moaningfrog.ui.components.activeSkin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val SERVER_TIMEOUT_MS = 5_000L

/** Online services; null when the app was built without app/google-services.json. */
class Online(
    val auth: AuthManager,
    val groups: GroupRepository,
    val leaderboard: LeaderboardRepository,
)

class AppContainer(app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(app)
    val profile = ProfileRepository(app)
    val online: Online? = createOnline(app)

    /**
     * Brings the groups up to date from the server, then re-posts the local bests where they
     * belong: home runs to the world boards, each group's runs to that group. Runs at start and
     * after joining or renaming, so every board shows the current nickname. A group never gets
     * a score that wasn't played on it.
     */
    fun syncLocalBest() {
        val online = online ?: return
        appScope.launch {
            refreshGroups(online)
            val s = settings.current()
            val p = profile.current()
            if (!p.hasNickname) return@launch
            val skin = s.activeSkin().id
            val week = WeekId.current()
            val lb = online.leaderboard
            if (s.worldBest > 0) lb.submitWorld(p.nickname, s.worldBest, s.worldBestLevel, skin, allTime = true, week = null)
            if (s.weekBestFor(week) > 0) lb.submitWorld(p.nickname, s.weekBest, s.weekBestLevel, skin, allTime = false, week = week)
            for (g in p.groups) {
                val b = s.groupBest(g.code)
                if (b.best > 0) lb.submitGroup(g.code, p.nickname, b.best, b.level, skin, allTime = true, week = null)
                if (b.weekBestFor(week) > 0) lb.submitGroup(g.code, p.nickname, b.weekBest, b.weekLevel, skin, allTime = false, week = week)
            }
        }
    }

    /**
     * Reads each group from the server (its name, whether it's private, whether this phone made
     * it), makes sure this phone is a member under its current nickname, and takes in any best
     * already on its boards. Offline, the saved info stays.
     */
    private suspend fun refreshGroups(online: Online) {
        val p = profile.current()
        val week = WeekId.current()
        for (g in p.groups) {
            val info = withTimeoutOrNull(SERVER_TIMEOUT_MS) { online.groups.fetch(g.code) } ?: continue
            profile.updateGroup(info)
            if (p.hasNickname) withTimeoutOrNull(SERVER_TIMEOUT_MS) { runCatching { online.groups.ensureMember(g.code, p.nickname) } }
            val (allTime, weekly) = online.leaderboard.ownGroupBests(g.code, week)
            settings.raiseGroupBest(g.code, allTime?.first, allTime?.second, weekly?.first, weekly?.second, week)
        }
    }

    /**
     * Posts a run: to group [groupCode]'s boards when it was played on that group, else to the
     * world boards. [allTime]/[week]: it beat that board's best / this week's.
     */
    suspend fun submitRun(score: Int, level: Int, allTime: Boolean, week: Long?, groupCode: String?): SubmitResult? {
        val online = online ?: return null
        val p = profile.current()
        if (!p.hasNickname || (!allTime && week == null)) return null
        val skin = settings.current().activeSkin().id
        return if (groupCode != null) {
            online.leaderboard.submitGroup(groupCode, p.nickname, score, level, skin, allTime, week)
        } else {
            online.leaderboard.submitWorld(p.nickname, score, level, skin, allTime, week)
        }
    }

    /** Saves a group just created or joined (the server side is done), and posts the local bests to it. */
    suspend fun addGroup(group: GroupInfo) {
        profile.addGroup(group)
        syncLocalBest()
    }

    /** Leaves group [code]: off its boards and its player list, and off this phone's list. */
    suspend fun leaveGroup(code: String) {
        profile.removeGroup(code)
        settings.forgetGroup(code)
        val online = online ?: return
        appScope.launch {
            online.leaderboard.leaveGroup(code, WeekId.current())
            online.groups.leave(code)
        }
    }

    /** The creator makes group [code] private or public. Returns false when it didn't work. */
    suspend fun setGroupPrivate(code: String, isPrivate: Boolean): Boolean {
        val online = online ?: return false
        val group = profile.current().group(code) ?: return false
        if (!online.groups.setPrivate(code, isPrivate)) return false
        profile.updateGroup(group.copy(isPrivate = isPrivate))
        return true
    }

    private fun createOnline(app: Application): Online? {
        if (!BuildConfig.HAS_FIREBASE) return null
        val firebase = FirebaseApp.getApps(app).firstOrNull() ?: FirebaseApp.initializeApp(app) ?: return null
        val auth = AuthManager(FirebaseAuth.getInstance(firebase))
        val db = FirebaseFirestore.getInstance(firebase)
        return Online(auth, GroupRepository(db, auth), LeaderboardRepository(db, auth))
    }
}

class MoaningFrogApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Sign in quietly in the background so the leaderboard is ready when needed.
        container.online?.let { online ->
            container.appScope.launch {
                online.auth.ensureSignedIn()
                container.syncLocalBest()
            }
        }
    }
}
