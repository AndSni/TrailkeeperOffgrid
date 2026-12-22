package com.asnidev.trailkeeperoffgrid.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

private val Context.whatsNewStore: DataStore<Preferences> by
    preferencesDataStore(name = "trailkeeper_offgrid_whats_new")

/**
 * The last versionCode whose welcome / what's new note the user closed.
 * Same cached-value + suspend-setter shape as [ListSortPrefs]. [NONE] means
 * the note was never closed (fresh install, or an update from a version that
 * had no note).
 */
object WhatsNewPrefs {
    const val NONE = -1
    private val KEY = intPreferencesKey("last_seen_version_code")
    private lateinit var appContext: Context
    @Volatile private var cached = NONE

    fun init(context: Context) {
        appContext = context.applicationContext
        runBlocking { cached = appContext.whatsNewStore.data.first()[KEY] ?: NONE }
    }

    fun lastSeen(): Int = cached

    suspend fun setLastSeen(versionCode: Int) {
        appContext.whatsNewStore.edit { it[KEY] = versionCode }
        cached = versionCode
    }
}
