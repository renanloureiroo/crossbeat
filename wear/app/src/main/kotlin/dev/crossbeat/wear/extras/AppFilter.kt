package dev.crossbeat.wear.extras

import dev.crossbeat.wear.AppGraph
import kotlinx.coroutines.launch

/**
 * Entry point used by notify/ for every ANCS notification that is not an incoming call,
 * after its attributes arrive. Backed by [AppFilterStore].
 */
object AppFilter {
    /** True if notifications from [appId] must not be shown. In-memory, safe on any thread. */
    fun isMuted(appId: String): Boolean = AppFilterStore.isMuted(appId)

    /**
     * Records an app seen through ANCS, so it shows up in the filter lists. When the catalog
     * changes, the new [dev.crossbeat.protocol.v1.AppCatalog] goes to the iPhone (if Ready).
     */
    fun onAppSeen(appId: String, displayName: String) {
        if (!AppFilterStore.state.value.wouldChange(appId, displayName)) return
        AppGraph.scope.launch {
            if (AppFilterStore.update { it.withSeen(appId, displayName) }) {
                ExtrasModule.publishCatalog()
            }
        }
    }
}
