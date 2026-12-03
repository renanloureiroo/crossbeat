package dev.crossbeat.probe.ancs

import dev.crossbeat.probe.log.EventLog

/** data-model.md → Evento de notificação (fields read from the Notification Source). */
data class AncsEvent(
    val event: String,
    val flags: Int,
    val category: Int,
    val count: Int,
    val uid: Long,
) {
    val isPreExisting: Boolean get() = flags and FLAG_PRE_EXISTING != 0

    companion object {
        const val FLAG_SILENT = 1 shl 0
        const val FLAG_IMPORTANT = 1 shl 1
        const val FLAG_PRE_EXISTING = 1 shl 2
    }
}

/**
 * Notification Source packet, 8 bytes (contracts/ble-link.md):
 * EventID, EventFlags, CategoryID, CategoryCount, NotificationUID (uint32 little-endian).
 */
object NotificationSourceParser {
    fun parse(value: ByteArray): AncsEvent? {
        if (value.size < 8) return null
        val event = when (value[0].toInt() and 0xFF) {
            0 -> "added"
            1 -> "modified"
            2 -> "removed"
            else -> "unknown-${value[0].toInt() and 0xFF}"
        }
        val uid = (value[4].toLong() and 0xFF) or
            ((value[5].toLong() and 0xFF) shl 8) or
            ((value[6].toLong() and 0xFF) shl 16) or
            ((value[7].toLong() and 0xFF) shl 24)
        return AncsEvent(
            event = event,
            flags = value[1].toInt() and 0xFF,
            category = value[2].toInt() and 0xFF,
            count = value[3].toInt() and 0xFF,
            uid = uid,
        )
    }

    /** Parses and writes `ancs_event`. Malformed packets are logged as `ancs_event` with event=malformed. */
    fun handle(value: ByteArray): AncsEvent? {
        val parsed = parse(value)
        if (parsed == null) {
            EventLog.write("ancs_event", mapOf("event" to "malformed", "size" to value.size))
            return null
        }
        EventLog.write(
            "ancs_event",
            mapOf(
                "event" to parsed.event,
                "category" to parsed.category,
                "uid" to parsed.uid,
                "flags" to parsed.flags,
                "count" to parsed.count,
            ),
        )
        return parsed
    }
}
