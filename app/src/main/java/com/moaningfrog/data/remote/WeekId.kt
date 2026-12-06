package com.moaningfrog.data.remote

/**
 * Leaderboard weeks: Monday 00:00 UTC to the next Monday, numbered from the epoch week.
 * 1970-01-01 was a Thursday, hence the +3. The Firestore rules compute the same number from
 * the server clock, so a score can only be written to the current week.
 */
object WeekId {
    private const val DAY_MS = 86_400_000L
    private const val HOUR_MS = 3_600_000L
    private const val MINUTE_MS = 60_000L

    fun of(epochMs: Long): Long = Math.floorDiv(Math.floorDiv(epochMs, DAY_MS) + 3, 7)

    fun current(): Long = of(System.currentTimeMillis())

    /** When [week] starts (Monday 00:00 UTC), in epoch milliseconds. */
    fun startMs(week: Long): Long = (week * 7 - 3) * DAY_MS

    fun endMs(week: Long): Long = startMs(week + 1)

    /** "Resets in 3d 4h", "Resets in 5h 12m" or "Resets in 9m". */
    fun resetsIn(nowMs: Long): String {
        val left = (endMs(of(nowMs)) - nowMs).coerceAtLeast(0)
        val d = left / DAY_MS
        val h = left % DAY_MS / HOUR_MS
        val m = left % HOUR_MS / MINUTE_MS
        return "Resets in " + when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            else -> "${maxOf(m, 1)}m"
        }
    }
}
