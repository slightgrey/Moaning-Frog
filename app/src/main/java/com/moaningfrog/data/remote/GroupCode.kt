package com.moaningfrog.data.remote

import kotlin.random.Random

/** Short, shareable group codes such as `RBBT42`. No 0/O or 1/I, so they read aloud cleanly. */
object GroupCode {
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    const val LENGTH = 6

    fun generate(random: Random = Random.Default): String =
        buildString(LENGTH) { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    /** Uppercases and removes spaces and dashes the user may have typed. */
    fun normalize(input: String): String =
        input.uppercase().filterNot { it.isWhitespace() || it == '-' }

    fun isValid(code: String): Boolean = code.length == LENGTH && code.all { it in ALPHABET }
}
