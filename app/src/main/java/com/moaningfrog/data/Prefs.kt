package com.moaningfrog.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

/** One DataStore file for the whole app. */
val Context.prefs: DataStore<Preferences> by preferencesDataStore(name = "moaning_frog")
