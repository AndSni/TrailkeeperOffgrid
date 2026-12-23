package com.asnidev.trailkeeperoffgrid.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.formSeedStore: DataStore<Preferences> by
    preferencesDataStore(name = "trailkeeper_offgrid_form_seed")

/** Remembers that the default inspection forms were added once. */
object FormSeedPrefs {
    private val SEEDED = booleanPreferencesKey("default_forms_seeded")

    suspend fun isSeeded(context: Context): Boolean =
        context.applicationContext.formSeedStore.data.first()[SEEDED] ?: false

    suspend fun setSeeded(context: Context, value: Boolean) {
        context.applicationContext.formSeedStore.edit { it[SEEDED] = value }
    }
}
