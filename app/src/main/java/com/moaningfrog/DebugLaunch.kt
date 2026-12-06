package com.moaningfrog

import android.content.Intent

/**
 * Debug builds only: start options for taking screenshots without touching the phone
 * (Xiaomi phones refuse `adb shell input`, but `am start` works):
 *
 *   adb shell am start -S -n com.moaningfrog/.MainActivity --es screen Leaderboard
 *   adb shell am start -S -n com.moaningfrog/.MainActivity --es screen Game --ei autopilot 6
 *
 * `screen` is a [Screen] name. `autopilot` steers through the gaps until that score, then lets
 * the tadpole sink (so the run ends on the game-over card). Runs it plays aren't new bests
 * unless they beat the phone's best, so keep it low.
 */
object DebugLaunch {
    var screen: String? = null
        private set
    var autopilot: Int = 0
        private set

    fun read(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        screen = intent.getStringExtra("screen")
        autopilot = intent.getIntExtra("autopilot", 0)
    }
}
