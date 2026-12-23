package com.asnidev.trailkeeperoffgrid.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.hourValueStore: DataStore<Preferences> by
    preferencesDataStore(name = "trailkeeper_offgrid_hour_value")

/**
 * The optional value of one volunteer hour (amount + currency text), used only
 * in the hours CSV. No value is stored until the user sets one; a stored value
 * that fails [HourValueRules] reads as "not set".
 */
object HourValuePrefs {
    private val AMOUNT = doublePreferencesKey("amount")
    private val CURRENCY = stringPreferencesKey("currency")

    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun Preferences.toValue(): HourValue? {
        val a = this[AMOUNT] ?: return null
        val c = this[CURRENCY]?.trim() ?: return null
        return if (HourValueRules.check(a, c) == null) HourValue(a, c) else null
    }

    fun flow(): Flow<HourValue?> = appContext.hourValueStore.data.map { it.toValue() }

    suspend fun current(): HourValue? = appContext.hourValueStore.data.first().toValue()

    /** Throws [IllegalArgumentException] with a user-readable text on bad input; stores nothing then. */
    suspend fun set(amount: Double, currency: String) {
        HourValueRules.check(amount, currency)?.let { throw IllegalArgumentException(it) }
        appContext.hourValueStore.edit {
            it[AMOUNT] = amount
            it[CURRENCY] = currency.trim()
        }
    }

    suspend fun clear() {
        appContext.hourValueStore.edit { it.clear() }
    }
}
