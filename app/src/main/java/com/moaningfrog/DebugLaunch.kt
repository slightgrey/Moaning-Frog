package com.moaningfrog

import android.content.Intent
import com.moaningfrog.data.remote.GroupInfo

/**
 * Debug builds only: start options for taking screenshots without touching the phone
 * (Xiaomi phones refuse `adb shell input`, but `am start` works):
 *
 *   adb shell am start -S -n com.moaningfrog/.MainActivity --es screen Leaderboard
 *   adb shell am start -S -n com.moaningfrog/.MainActivity --es screen Game --ei autopilot 6
 *
 *   adb shell am start -S -n com.moaningfrog/.MainActivity --es screen GroupDetail --es group PRTY42  *       --es groups "PRTY42,Friday Karaoke Crew,public,mine;SPND77,Secret Pond Club,private,mine"
 *
 * `screen` is a [Screen] name. `autopilot` steers through the gaps until that score, then lets
 * the tadpole sink (so the run ends on the game-over card). Runs it plays aren't new bests
 * unless they beat the phone's best, so keep it low. `groups` shows these groups instead of the
 * phone's own (in memory only, nothing is saved); `group` is the one GroupDetail opens.
 * `--ez screenshot true` hides debug-only parts of screens, so they look like the release.
 */
object DebugLaunch {
    var screen: String? = null
        private set
    var autopilot: Int = 0
        private set
    var groups: List<GroupInfo>? = null
        private set
    var group: String? = null
        private set
    var screenshot: Boolean = false
        private set

    fun read(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        screen = intent.getStringExtra("screen")
        autopilot = intent.getIntExtra("autopilot", 0)
        groups = intent.getStringExtra("groups")?.split(';')?.mapNotNull { g ->
            val f = g.split(',')
            if (f.size < 4) null else GroupInfo(f[0], f[1], isPrivate = f[2] == "private", mine = f[3] == "mine")
        }
        group = intent.getStringExtra("group")
        screenshot = intent.getBooleanExtra("screenshot", false)
    }
}
