package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.AppCatalog
import dev.crossbeat.protocol.v1.AppInfo
import dev.crossbeat.protocol.v1.NotificationFilter
import java.util.Base64

/** One row of the app filter list. */
data class AppEntry(val appId: String, val displayName: String, val muted: Boolean)

/**
 * Pure state of the notification filter: apps seen through ANCS (id -> display name) and the
 * muted set. The watch is the source of truth (docs/protocolo.md, "Filtros").
 * Every `with*` returns `this` when nothing changed, so `new != old` is the change detection.
 */
data class FilterState(
    val seen: Map<String, String> = emptyMap(),
    val muted: Set<String> = emptySet(),
) {
    fun isMuted(appId: String): Boolean = appId in muted

    /** True if [withSeen] would change the state (cheap check for the notification hot path). */
    fun wouldChange(appId: String, displayName: String): Boolean {
        if (appId.isBlank()) return false
        val current = seen[appId] ?: return true
        return displayName.isNotBlank() && displayName != current
    }

    /** Adds a new app, or updates its name when ANCS reports a different non-blank one. */
    fun withSeen(appId: String, displayName: String): FilterState {
        if (!wouldChange(appId, displayName)) return this
        return copy(seen = seen + (appId to displayName.trim()))
    }

    fun withMuted(appId: String, muted: Boolean): FilterState {
        if (appId.isBlank() || isMuted(appId) == muted) return this
        return copy(muted = if (muted) this.muted + appId else this.muted - appId)
    }

    /** Full replacement of the muted list. Unknown apps are kept (spec 005, edge cases). */
    fun applying(filter: NotificationFilter): FilterState {
        val newMuted = filter.muted_app_ids.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return if (newMuted == muted) this else copy(muted = newMuted)
    }

    /**
     * Apps seen through ANCS plus muted apps never seen here, with their current muted state,
     * sorted by id for a stable message. The iPhone shows exactly this state.
     */
    fun toCatalog(): AppCatalog = AppCatalog(
        apps = (seen.keys + muted).sorted().map { id ->
            AppInfo(app_id = id, display_name = seen[id].orEmpty(), muted = id in muted)
        },
    )

    /** Seen apps plus muted apps never seen here, sorted by name for the UI. */
    fun entries(): List<AppEntry> {
        val ids = seen.keys + muted
        return ids.map { id ->
            val name = seen[id]?.takeIf { it.isNotBlank() } ?: id
            AppEntry(appId = id, displayName = name, muted = id in muted)
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
    }
}

/** Persistence format of [FilterState.seen]: base64 of an encoded [AppCatalog]. */
object FilterStateCodec {
    fun encodeSeen(seen: Map<String, String>): String =
        Base64.getEncoder().encodeToString(FilterState(seen = seen).toCatalog().encode())

    fun decodeSeen(encoded: String?): Map<String, String> {
        if (encoded.isNullOrEmpty()) return emptyMap()
        return runCatching {
            AppCatalog.ADAPTER.decode(Base64.getDecoder().decode(encoded))
                .apps.filter { it.app_id.isNotBlank() }
                .associate { it.app_id to it.display_name }
        }.getOrDefault(emptyMap())
    }
}
