package com.moaningfrog.data

/** This phone's best run on one group's boards: all-time, and in leaderboard week [weekId]. */
data class GroupBest(
    val code: String,
    val best: Int = 0,
    val level: Int = 1,
    val weekBest: Int = 0,
    val weekLevel: Int = 1,
    val weekId: Long = -1,
) {
    /** This week's best, or 0 once the week is over. */
    fun weekBestFor(week: Long): Int = if (weekId == week) weekBest else 0
}

/** What a run did to a group's bests. */
data class GroupRunResult(val bests: List<GroupBest>, val newBest: Boolean, val newWeekBest: Boolean)

/** Per-group bests, stored as one line per group. Pure, so it's unit-tested. */
object GroupBests {
    fun encode(bests: List<GroupBest>): String = bests.joinToString("\n") {
        listOf(it.code, it.best, it.level, it.weekBest, it.weekLevel, it.weekId).joinToString("\t")
    }

    fun decode(text: String?): List<GroupBest> = text.orEmpty().lines().mapNotNull { line ->
        val f = line.split('\t')
        if (f.size < 6 || f[0].isBlank()) return@mapNotNull null
        GroupBest(
            code = f[0],
            best = f[1].toIntOrNull() ?: 0,
            level = f[2].toIntOrNull() ?: 1,
            weekBest = f[3].toIntOrNull() ?: 0,
            weekLevel = f[4].toIntOrNull() ?: 1,
            weekId = f[5].toLongOrNull() ?: -1,
        )
    }

    /**
     * A run of [score] at [level] on group [code]. [week] is null for runs that never count for
     * the week (debug runs). Equal scores are no news.
     */
    fun record(bests: List<GroupBest>, code: String, score: Int, level: Int, week: Long?): GroupRunResult {
        val old = bests.firstOrNull { it.code == code } ?: GroupBest(code)
        val newBest = score > old.best
        val newWeekBest = week != null && score > old.weekBestFor(week)
        var g = old
        if (newBest) g = g.copy(best = score, level = level)
        if (newWeekBest) g = g.copy(weekBest = score, weekLevel = level, weekId = week!!)
        return GroupRunResult(replace(bests, g), newBest, newWeekBest)
    }

    /** Raises [code]'s bests to what the server already has (e.g. from before this phone kept them). */
    fun raise(bests: List<GroupBest>, code: String, best: Int?, level: Int?, weekBest: Int?, weekLevel: Int?, week: Long): List<GroupBest> {
        var g = bests.firstOrNull { it.code == code } ?: GroupBest(code)
        if (best != null && best > g.best) g = g.copy(best = best, level = level ?: 1)
        if (weekBest != null && weekBest > g.weekBestFor(week)) g = g.copy(weekBest = weekBest, weekLevel = weekLevel ?: 1, weekId = week)
        return replace(bests, g)
    }

    fun remove(bests: List<GroupBest>, code: String): List<GroupBest> = bests.filterNot { it.code == code }

    private fun replace(bests: List<GroupBest>, g: GroupBest) =
        if (bests.any { it.code == g.code }) bests.map { if (it.code == g.code) g else it } else bests + g
}
