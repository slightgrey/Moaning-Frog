package com.moaningfrog.data.remote

/** The name a group's creator gives it, e.g. "Friday Karaoke Crew". The code is still generated. */
object GroupName {
    const val MIN = 2

    /** The Firestore rules allow up to 40; 24 keeps it on one line in the leaderboard tab. */
    const val MAX = 24

    fun clean(name: String): String = name.trim().replace(Regex("""\s+"""), " ").take(MAX).trim()

    fun isValid(name: String): Boolean = clean(name).length >= MIN

    /** What to show for a group: its name, or its code for a group saved before names were shown. */
    fun display(name: String, code: String): String = clean(name).ifBlank { code }
}
