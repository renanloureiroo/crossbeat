package dev.crossbeat.wear.extras

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Seen apps and muted set, persisted in DataStore and mirrored in memory so that
 * [AppFilter.isMuted] never touches the disk.
 */
object AppFilterStore {
    private const val TAG = "AppFilterStore"
    private val SEEN = stringPreferencesKey("seen")
    private val MUTED = stringSetPreferencesKey("muted")

    private val _state = MutableStateFlow(FilterState())
    val state: StateFlow<FilterState> = _state

    private val loaded = CompletableDeferred<Unit>()
    private val mutex = Mutex()

    @Volatile private var store: DataStore<Preferences>? = null

    fun init(context: Context, scope: CoroutineScope) {
        if (store != null) return
        val dataStore = context.applicationContext.appFilterDataStore
        store = dataStore
        scope.launch {
            try {
                val prefs = dataStore.data.first()
                val disk = FilterState(
                    seen = FilterStateCodec.decodeSeen(prefs[SEEN]),
                    muted = prefs[MUTED].orEmpty(),
                )
                mutex.withLock { _state.value = disk }
            } catch (e: Exception) {
                Log.w(TAG, "Could not load the app filter", e)
            } finally {
                loaded.complete(Unit)
            }
        }
    }

    fun isMuted(appId: String): Boolean = _state.value.isMuted(appId)

    /** Suspends until the persisted state is in memory. */
    suspend fun awaitLoaded() = loaded.await()

    /** Applies [transform] and persists the result. Returns true if the state changed. */
    suspend fun update(transform: (FilterState) -> FilterState): Boolean {
        loaded.await()
        return mutex.withLock {
            val old = _state.value
            val new = transform(old)
            if (new == old) return@withLock false
            _state.value = new
            persist(new)
            true
        }
    }

    private suspend fun persist(state: FilterState) {
        val dataStore = store ?: return
        try {
            dataStore.edit { prefs ->
                prefs[SEEN] = FilterStateCodec.encodeSeen(state.seen)
                prefs[MUTED] = state.muted
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not save the app filter", e)
        }
    }
}
