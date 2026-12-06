package com.moaningfrog

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.moaningfrog.data.ProfileRepository
import com.moaningfrog.data.SettingsRepository
import com.moaningfrog.data.remote.AuthManager
import com.moaningfrog.data.remote.GroupRepository
import com.moaningfrog.data.remote.LeaderboardRepository
import com.moaningfrog.data.remote.SubmitResult
import com.moaningfrog.ui.components.activeSkin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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
     * Pushes the local best to the boards, e.g. after joining a group or renaming,
     * so the group sees scores made before joining.
     */
    fun syncLocalBest() {
        val online = online ?: return
        appScope.launch {
            val s = settings.current()
            val p = profile.current()
            if (s.highScore > 0 && p.hasNickname) {
                online.leaderboard.submitBest(p.nickname, p.groupCode.ifBlank { null }, s.highScore, s.highScoreLevel, s.activeSkin().id)
            }
        }
    }

    /** A group joined before names were shown has no saved name: fetch it once. */
    fun refreshGroupName() {
        val online = online ?: return
        appScope.launch {
            val p = profile.current()
            if (!p.hasGroup || p.groupName.isNotBlank()) return@launch
            online.groups.fetchName(p.groupCode)?.let { profile.setGroupNameFor(p.groupCode, it) }
        }
    }

    suspend fun submitRun(score: Int, level: Int): SubmitResult? {
        val online = online ?: return null
        val p = profile.current()
        if (!p.hasNickname) return null
        return online.leaderboard.submitBest(p.nickname, p.groupCode.ifBlank { null }, score, level, settings.current().activeSkin().id)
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
                container.refreshGroupName()
            }
        }
    }
}
