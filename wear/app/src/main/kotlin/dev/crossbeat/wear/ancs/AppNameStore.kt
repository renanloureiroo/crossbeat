package dev.crossbeat.wear.ancs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Persistent cache of ANCS DisplayName per AppIdentifier (FR-005). The only notification-related
 * data written to disk (FR-015): app ids and names, never titles or messages.
 */
class AppNameStore(context: Context, private val scope: CoroutineScope) {
    private val store: DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("app_names") }
    private val cache = ConcurrentHashMap<String, String>()

    @Volatile
    private var loaded = false

    /** Loads the cache from disk; cheap after the first call. */
    suspend fun load() {
        if (loaded) return
        store.data.first().asMap().forEach { (k, v) -> if (v is String) cache.putIfAbsent(k.name, v) }
        loaded = true
    }

    fun get(appId: String): String? = cache[appId]

    fun put(appId: String, displayName: String) {
        if (cache[appId] == displayName) return
        cache[appId] = displayName
        scope.launch { store.edit { it[stringPreferencesKey(appId)] = displayName } }
    }

    fun all(): Map<String, String> = HashMap(cache)
}
