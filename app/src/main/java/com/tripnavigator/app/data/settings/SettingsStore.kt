package com.tripnavigator.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class AppSettings(
    /** The user's Google Maps Platform key, or the build-time default; blank when none. */
    val apiKey: String,
    val keyFromSettings: Boolean,
    /** Stop calling each Google API after this many calls in a calendar month. */
    val monthlyLimit: Int,
    /** How to read an ambiguous date like 05/06 in a plan: true = 5 June. */
    val dayFirst: Boolean,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsStore(
    private val context: Context,
    private val cipher: KeyCipher,
    private val defaultApiKey: String,
) {
    private object Keys {
        val apiKey = stringPreferencesKey("api_key_encrypted")
        val monthlyLimit = intPreferencesKey("monthly_limit")
        val dayFirst = booleanPreferencesKey("day_first")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val stored = p[Keys.apiKey]?.let { cipher.decrypt(it) }.orEmpty()
        AppSettings(
            apiKey = stored.ifBlank { defaultApiKey },
            keyFromSettings = stored.isNotBlank(),
            monthlyLimit = p[Keys.monthlyLimit] ?: DEFAULT_MONTHLY_LIMIT,
            dayFirst = p[Keys.dayFirst] ?: true,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setApiKey(key: String) {
        context.dataStore.edit { p ->
            if (key.isBlank()) p.remove(Keys.apiKey) else p[Keys.apiKey] = cipher.encrypt(key.trim())
        }
    }

    suspend fun setMonthlyLimit(limit: Int) {
        context.dataStore.edit { it[Keys.monthlyLimit] = limit.coerceIn(0, 100_000) }
    }

    suspend fun setDayFirst(dayFirst: Boolean) {
        context.dataStore.edit { it[Keys.dayFirst] = dayFirst }
    }

    companion object {
        /** Below the smallest free tier we use (Places Text Search Pro: 5,000 calls a month). */
        const val DEFAULT_MONTHLY_LIMIT = 4000
    }
}
