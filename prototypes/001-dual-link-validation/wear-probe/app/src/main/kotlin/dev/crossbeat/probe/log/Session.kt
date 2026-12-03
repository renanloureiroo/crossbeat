package dev.crossbeat.probe.log

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** data-model.md → Sessão de teste. Allowed values are kept as plain strings. */
data class SessionConfig(
    val sessionId: String,
    val kind: String,
    val topology: String,
    val strategy: String,
    val iosAppRole: String,
    val iosAppState: String,
    val startedAt: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("sessionId", sessionId)
        .put("kind", kind)
        .put("topology", topology)
        .put("strategy", strategy)
        .put("iosAppRole", iosAppRole)
        .put("iosAppState", iosAppState)
        .put("startedAt", startedAt)

    companion object {
        val KINDS = listOf("control", "exploratory", "interruptions", "endurance", "switch")
        val TOPOLOGIES = listOf("A", "B", "none")
        val IOS_ROLES = listOf("link-central", "link-peripheral", "notifier-only", "none")
        val IOS_STATES = listOf("foreground", "background", "force-quit")

        fun strategiesFor(topology: String): List<String> = when (topology) {
            "A" -> listOf("a-advertise", "a-outbound")
            "B" -> listOf("b-autoconnect", "b-scan")
            else -> listOf("none")
        }

        fun fromJson(json: JSONObject) = SessionConfig(
            sessionId = json.getString("sessionId"),
            kind = json.getString("kind"),
            topology = json.getString("topology"),
            strategy = json.getString("strategy"),
            iosAppRole = json.getString("iosAppRole"),
            iosAppState = json.getString("iosAppState"),
            startedAt = json.getLong("startedAt"),
        )

        /** `AAAAMMDD-HHMM-<forma>` (data-model.md). */
        fun newId(topology: String, now: Long = System.currentTimeMillis()): String =
            SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date(now)) + "-" + topology
    }
}

/**
 * The single open test session, persisted on disk so it survives a reboot
 * (data-model.md → Sessão de teste: "uma sessão aberta sobrevive ao reinício").
 */
object Session {
    private const val FILE = "open_session.json"
    private val _current = MutableStateFlow<SessionConfig?>(null)
    val current: StateFlow<SessionConfig?> = _current

    private fun file(context: Context) = File(context.filesDir, FILE)

    /** Loads the persisted open session, if any. Call before [EventLog.init]. */
    fun load(context: Context): SessionConfig? {
        val f = file(context)
        val config = if (f.exists()) {
            try {
                SessionConfig.fromJson(JSONObject(f.readText()))
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        _current.value = config
        return config
    }

    fun openSessionId(context: Context): String? = (current.value ?: load(context))?.sessionId

    /** Opens a session. Returns false when another session is already open. */
    @Synchronized
    fun start(context: Context, config: SessionConfig): Boolean {
        if (current.value != null) return false
        val f = file(context)
        val tmp = File(f.parentFile, "$FILE.tmp")
        tmp.writeText(config.toJson().toString())
        tmp.renameTo(f)
        _current.value = config
        EventLog.open(config.sessionId)
        EventLog.write(
            "session_start",
            mapOf(
                "sessionId" to config.sessionId,
                "kind" to config.kind,
                "topology" to config.topology,
                "strategy" to config.strategy,
                "iosAppRole" to config.iosAppRole,
                "iosAppState" to config.iosAppState,
            ),
        )
        return true
    }

    /** Closes the open session. There is no reopening. */
    @Synchronized
    fun end(context: Context) {
        val config = current.value ?: return
        EventLog.write("session_end", mapOf("sessionId" to config.sessionId))
        file(context).delete()
        _current.value = null
        EventLog.open(EventLog.IDLE_NAME)
    }
}
