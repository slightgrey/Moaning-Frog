package com.moaningfrog.data.remote

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/** Silent anonymous sign-in. The uid identifies this phone on the leaderboard. */
class AuthManager(private val auth: FirebaseAuth) {
    private val mutex = Mutex()

    val uid: String? get() = auth.currentUser?.uid

    /** Returns the uid, signing in if needed, or null when offline or Firebase refuses. */
    suspend fun ensureSignedIn(): String? = mutex.withLock {
        auth.currentUser?.uid ?: runCatching { auth.signInAnonymously().await().user?.uid }.getOrNull()
    }
}
