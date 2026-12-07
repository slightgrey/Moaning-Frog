package com.moaningfrog.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Settings(
    /** Personal best of any run, home or group: the menu's "Best" and skin unlocks. */
    val highScore: Int = 0,
    val highScoreLevel: Int = 1,
    /** Best run started from the home screen: what's on the Global board. */
    val worldBest: Int = 0,
    val worldBestLevel: Int = 1,
    /** Best runs played on each group, for that group's boards only. */
    val groupBests: List<GroupBest> = emptyList(),
    val calibrated: Boolean = false,
    val noiseFloorDb: Float = -60f,
    val loudDb: Float = -20f,
    /** The player's talking pitch from calibration, or 0 if not measured yet. Moan only uses it. */
    val talkPitchHz: Float = 0f,
    /** 0..1, higher = smaller sounds trigger a kick. 0.61 is the owner's tuned value. */
    val sensitivity: Float = 0.61f,
    /** Only a human voice kicks; claps, knocks and other noises are ignored. */
    val voiceOnly: Boolean = true,
    /** Strict: only moans ("ahh", humming) kick, each after a short pause; talking and laughing lock kicks for a moment. */
    val moanOnly: Boolean = true,
    val sfxOn: Boolean = true,
    /** The practice tutorial was finished or skipped; it shows before the first real game. */
    val tutorialDone: Boolean = false,
    /** The chosen tadpole look ([com.moaningfrog.game.Skin] id). */
    val skinId: String = "classic",
    /** Tap to kick, for debugging and quiet places. */
    val tapMode: Boolean = false,
    /** Debug builds only: start runs at this level. */
    val debugStartLevel: Int = 1,
    /** Best home run in leaderboard week [weekBestId] ([com.moaningfrog.data.remote.WeekId]): the This week board. */
    val weekBest: Int = 0,
    val weekBestLevel: Int = 1,
    val weekBestId: Long = -1,
) {
    /** This week's best, or 0 once the week is over. */
    fun weekBestFor(week: Long): Int = if (weekBestId == week) weekBest else 0

    fun groupBest(code: String): GroupBest = groupBests.firstOrNull { it.code == code } ?: GroupBest(code)

    /** Moan-only implies voice-only. */
    val voiceRequired: Boolean get() = moanOnly || voiceOnly
}

class SettingsRepository(private val context: Context) {
    private object Keys {
        val highScore = intPreferencesKey("high_score")
        val highScoreLevel = intPreferencesKey("high_score_level")
        val worldBest = intPreferencesKey("world_best")
        val worldBestLevel = intPreferencesKey("world_best_level")
        val groupBests = stringPreferencesKey("group_bests")
        val calibrated = booleanPreferencesKey("calibrated")
        val noiseFloorDb = floatPreferencesKey("noise_floor_db")
        val loudDb = floatPreferencesKey("loud_db")
        val talkPitchHz = floatPreferencesKey("talk_pitch_hz")
        val sensitivity = floatPreferencesKey("sensitivity")
        val sfxOn = booleanPreferencesKey("sfx_on")
        val voiceOnly = booleanPreferencesKey("voice_only")
        val moanOnly = booleanPreferencesKey("moan_only")
        val tapMode = booleanPreferencesKey("tap_mode")
        val tutorialDone = booleanPreferencesKey("tutorial_done")
        val skinId = stringPreferencesKey("skin_id")
        val debugStartLevel = intPreferencesKey("debug_start_level")
        val weekBest = intPreferencesKey("week_best")
        val weekBestLevel = intPreferencesKey("week_best_level")
        val weekBestId = longPreferencesKey("week_best_id")
    }

    val settings: Flow<Settings> = context.prefs.data.map { p ->
        val d = Settings()
        Settings(
            highScore = p[Keys.highScore] ?: d.highScore,
            highScoreLevel = p[Keys.highScoreLevel] ?: d.highScoreLevel,
            // Before 1.2 every run went worldwide, so the old best is the world best.
            worldBest = p[Keys.worldBest] ?: p[Keys.highScore] ?: d.worldBest,
            worldBestLevel = p[Keys.worldBestLevel] ?: p[Keys.highScoreLevel] ?: d.worldBestLevel,
            groupBests = GroupBests.decode(p[Keys.groupBests]),
            calibrated = p[Keys.calibrated] ?: d.calibrated,
            noiseFloorDb = p[Keys.noiseFloorDb] ?: d.noiseFloorDb,
            loudDb = p[Keys.loudDb] ?: d.loudDb,
            talkPitchHz = p[Keys.talkPitchHz] ?: d.talkPitchHz,
            sensitivity = p[Keys.sensitivity] ?: d.sensitivity,
            sfxOn = p[Keys.sfxOn] ?: d.sfxOn,
            voiceOnly = p[Keys.voiceOnly] ?: d.voiceOnly,
            moanOnly = p[Keys.moanOnly] ?: d.moanOnly,
            tapMode = p[Keys.tapMode] ?: d.tapMode,
            tutorialDone = p[Keys.tutorialDone] ?: d.tutorialDone,
            skinId = p[Keys.skinId] ?: d.skinId,
            debugStartLevel = p[Keys.debugStartLevel] ?: d.debugStartLevel,
            weekBest = p[Keys.weekBest] ?: d.weekBest,
            weekBestLevel = p[Keys.weekBestLevel] ?: d.weekBestLevel,
            weekBestId = p[Keys.weekBestId] ?: d.weekBestId,
        )
    }

    suspend fun current(): Settings = settings.first()

    /** Saves the run if it beats the local best. Returns true when it was a new best. */
    suspend fun recordRun(score: Int, level: Int): Boolean {
        var improved = false
        context.prefs.edit { p ->
            if (score > (p[Keys.highScore] ?: 0)) {
                p[Keys.highScore] = score
                p[Keys.highScoreLevel] = level
                improved = true
            }
        }
        return improved
    }

    /** Saves a home run if it beats the world best. Returns true when it was a new world best. */
    suspend fun recordWorldRun(score: Int, level: Int): Boolean {
        var improved = false
        context.prefs.edit { p ->
            if (score > (p[Keys.worldBest] ?: p[Keys.highScore] ?: 0)) {
                p[Keys.worldBest] = score
                p[Keys.worldBestLevel] = level
                improved = true
            }
        }
        return improved
    }

    /** Saves a run played on group [code]; [week] is null when it can't count for the week. */
    suspend fun recordGroupRun(code: String, score: Int, level: Int, week: Long?): GroupRunResult {
        var result = GroupRunResult(emptyList(), newBest = false, newWeekBest = false)
        context.prefs.edit { p ->
            result = GroupBests.record(GroupBests.decode(p[Keys.groupBests]), code, score, level, week)
            p[Keys.groupBests] = GroupBests.encode(result.bests)
        }
        return result
    }

    /** Raises group [code]'s local bests to what its boards already hold. */
    suspend fun raiseGroupBest(code: String, best: Int?, level: Int?, weekBest: Int?, weekLevel: Int?, week: Long) =
        context.prefs.edit { p ->
            p[Keys.groupBests] = GroupBests.encode(GroupBests.raise(GroupBests.decode(p[Keys.groupBests]), code, best, level, weekBest, weekLevel, week))
        }

    suspend fun forgetGroup(code: String) = context.prefs.edit { p ->
        p[Keys.groupBests] = GroupBests.encode(GroupBests.remove(GroupBests.decode(p[Keys.groupBests]), code))
    }

    /** Saves a home run if it beats this week's best. Returns true when it was a new weekly best. */
    suspend fun recordWeekRun(score: Int, level: Int, week: Long): Boolean {
        var improved = false
        context.prefs.edit { p ->
            val current = if (p[Keys.weekBestId] == week) p[Keys.weekBest] ?: 0 else 0
            if (score > current) {
                p[Keys.weekBest] = score
                p[Keys.weekBestLevel] = level
                p[Keys.weekBestId] = week
                improved = true
            }
        }
        return improved
    }

    suspend fun saveCalibration(noiseFloorDb: Float, loudDb: Float, talkPitchHz: Float) {
        context.prefs.edit {
            it[Keys.noiseFloorDb] = noiseFloorDb
            it[Keys.loudDb] = loudDb
            it[Keys.talkPitchHz] = talkPitchHz
            it[Keys.calibrated] = true
        }
    }

    suspend fun setSensitivity(value: Float) = context.prefs.edit { it[Keys.sensitivity] = value.coerceIn(0f, 1f) }
    suspend fun setSfxOn(value: Boolean) = context.prefs.edit { it[Keys.sfxOn] = value }
    suspend fun setVoiceOnly(value: Boolean) = context.prefs.edit { it[Keys.voiceOnly] = value }
    suspend fun setMoanOnly(value: Boolean) = context.prefs.edit { it[Keys.moanOnly] = value }
    suspend fun setTapMode(value: Boolean) = context.prefs.edit { it[Keys.tapMode] = value }
    suspend fun setTutorialDone(value: Boolean) = context.prefs.edit { it[Keys.tutorialDone] = value }
    suspend fun setSkin(id: String) = context.prefs.edit { it[Keys.skinId] = id }
    suspend fun setDebugStartLevel(value: Int) = context.prefs.edit { it[Keys.debugStartLevel] = value.coerceIn(1, 30) }

    suspend fun resetHighScore() = context.prefs.edit {
        it.remove(Keys.highScore)
        it.remove(Keys.highScoreLevel)
        it.remove(Keys.worldBest)
        it.remove(Keys.worldBestLevel)
    }
}
