package com.moaningfrog.game

/** Extra decoration drawn on top of a skin's colors. */
enum class SkinPattern { Plain, Spots, Shine, Rainbow }

/**
 * Tadpole looks, unlocked by your best score on this phone. Pure and testable: colors are
 * ARGB longs, so this file has no Android imports. The [id] is what's stored in settings and
 * shown on the leaderboard, so never rename one.
 */
enum class Skin(
    val id: String,
    val displayName: String,
    val body: Long,
    val belly: Long,
    /** Best score (obstacles passed) needed to unlock. */
    val unlockAt: Int,
    val pattern: SkinPattern = SkinPattern.Plain,
    /** Spot or shine color, for patterns that use one. */
    val accent: Long = 0xFFFFFFFF,
) {
    Classic("classic", "Classic", 0xFF27313A, 0xFF55636E, unlockAt = 0),
    Leaf("leaf", "Leaf", 0xFF3E8E41, 0xFFB5E27A, unlockAt = 10),
    Koi("koi", "Koi", 0xFFF4F1EA, 0xFFFFFFFF, unlockAt = 25, pattern = SkinPattern.Spots, accent = 0xFFF0712C),
    Golden("golden", "Golden", 0xFFE0A526, 0xFFFFE08A, unlockAt = 50, pattern = SkinPattern.Shine, accent = 0xFFFFF6D0),
    Ghost("ghost", "Ghost", 0x99D7E9F5, 0xCCFFFFFF, unlockAt = 100),
    Rainbow("rainbow", "Rainbow", 0xFFE84855, 0xFFFFFFFF, unlockAt = 200, pattern = SkinPattern.Rainbow),
    ;

    fun isUnlocked(best: Int): Boolean = best >= unlockAt

    companion object {
        val Default = Classic

        /** The skin with this id, or [Default] for an unknown or missing id. */
        fun byId(id: String?): Skin = entries.firstOrNull { it.id == id } ?: Default

        fun unlocked(best: Int): List<Skin> = entries.filter { it.isUnlocked(best) }

        /** Skins that a new best of [newBest] unlocks, coming from [previousBest]. */
        fun newlyUnlocked(previousBest: Int, newBest: Int): List<Skin> =
            entries.filter { !it.isUnlocked(previousBest) && it.isUnlocked(newBest) }

        /** The next skin still locked at [best], or null when all are unlocked. */
        fun nextLocked(best: Int): Skin? = entries.firstOrNull { !it.isUnlocked(best) }
    }
}
