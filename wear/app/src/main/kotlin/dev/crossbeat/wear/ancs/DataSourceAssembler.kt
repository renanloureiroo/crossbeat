package dev.crossbeat.wear.ancs

import java.io.ByteArrayOutputStream

/** A complete Data Source response. */
sealed interface DataSourceResponse {
    /** Attributes keyed by NotificationAttributeID. */
    data class NotificationAttributes(val uid: Int, val attributes: Map<Int, String>) : DataSourceResponse

    /** Attributes keyed by AppAttributeID. */
    data class AppAttributes(val appId: String, val attributes: Map<Int, String>) : DataSourceResponse
}

/**
 * Reassembles one Data Source response that may span several GATT notifications.
 *
 * The ANCS answers one Control Point command at a time, so the client keeps one assembler per
 * command in flight. The response is complete when every requested attribute was parsed
 * (iOS returns them in the requested order, each as `id (1) | length (u16 LE) | value`).
 */
class DataSourceAssembler private constructor(
    private val commandId: Int,
    private val expectedAttributes: Int,
) {
    private val buffer = ByteArrayOutputStream()

    /** True once [append] saw a header that does not match the command (the response is unusable). */
    var failed: Boolean = false
        private set

    /** Appends one Data Source packet. Returns the response once complete, else null. */
    fun append(packet: ByteArray): DataSourceResponse? {
        if (failed) return null
        buffer.write(packet)
        val b = buffer.toByteArray()
        if (b.isEmpty()) return null
        if ((b[0].toInt() and 0xFF) != commandId) {
            failed = true
            return null
        }
        return when (commandId) {
            Ancs.CMD_GET_NOTIFICATION_ATTRIBUTES -> parseNotification(b)
            else -> parseApp(b)
        }
    }

    private fun parseNotification(b: ByteArray): DataSourceResponse? {
        if (b.size < 5) return null
        val attrs = parseAttributes(b, 5) ?: return null
        return DataSourceResponse.NotificationAttributes(readU32(b, 1), attrs)
    }

    private fun parseApp(b: ByteArray): DataSourceResponse? {
        val nul = (1 until b.size).firstOrNull { b[it].toInt() == 0 } ?: return null
        val appId = String(b, 1, nul - 1, Charsets.UTF_8)
        val attrs = parseAttributes(b, nul + 1) ?: return null
        return DataSourceResponse.AppAttributes(appId, attrs)
    }

    /** Parses [expectedAttributes] tuples from [start]; null when more bytes are needed. */
    private fun parseAttributes(b: ByteArray, start: Int): Map<Int, String>? {
        val out = LinkedHashMap<Int, String>()
        var i = start
        while (out.size < expectedAttributes) {
            if (i + 3 > b.size) return null
            val id = b[i].toInt() and 0xFF
            val len = (b[i + 1].toInt() and 0xFF) or ((b[i + 2].toInt() and 0xFF) shl 8)
            if (i + 3 + len > b.size) return null
            out[id] = String(b, i + 3, len, Charsets.UTF_8)
            i += 3 + len
        }
        return out
    }

    companion object {
        fun forNotification(attributes: List<AttributeRequest> = Ancs.NOTIFICATION_ATTRIBUTES) =
            DataSourceAssembler(Ancs.CMD_GET_NOTIFICATION_ATTRIBUTES, attributes.size)

        fun forApp(attributeCount: Int = 1) = DataSourceAssembler(Ancs.CMD_GET_APP_ATTRIBUTES, attributeCount)
    }
}
