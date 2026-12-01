package org.openband.companion.core.privacy

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.privacyStore by preferencesDataStore(name = "privacy_settings")

/** Persists the user's [NetworkMode] (DataStore Preferences). Defaults to [NetworkMode.OFFLINE]. */
class NetworkModeRepository(context: Context) {
    private val store = context.applicationContext.privacyStore
    private val key = stringPreferencesKey("network_mode")

    val mode: Flow<NetworkMode> = store.data.map { prefs ->
        prefs[key]?.let { runCatching { NetworkMode.valueOf(it) }.getOrNull() } ?: NetworkMode.OFFLINE
    }

    suspend fun setMode(mode: NetworkMode) {
        store.edit { it[key] = mode.name }
    }
}
