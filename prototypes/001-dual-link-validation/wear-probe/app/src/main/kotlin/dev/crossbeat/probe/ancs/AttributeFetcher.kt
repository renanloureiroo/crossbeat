package dev.crossbeat.probe.ancs

import android.os.Handler
import dev.crossbeat.probe.link.BleIds
import dev.crossbeat.probe.log.EventLog
import java.io.ByteArrayOutputStream

/**
 * Get Notification Attributes over the Control Point, response reassembled from the
 * Data Source (contracts/ble-link.md). Only for `added` events. One request in flight
 * at a time, so Data Source packets are never interleaved.
 *
 * Privacy (contracts/ble-link.md → Privacidade): the title is read only to extract the
 * test sequence and is never written; `testSeq` is written only for the probe app.
 */
class AttributeFetcher(
    private val handler: Handler,
    /** Writes to the Control Point with response; returns false if the write could not be queued. */
    private val writeControlPoint: (ByteArray) -> Boolean,
) {
    private val queue = ArrayDeque<Long>()
    private var inFlight: Long? = null
    private val buffer = ByteArrayOutputStream()
    private val timeout = Runnable { fail("timeout") }

    fun request(uid: Long) {
        queue.addLast(uid)
        pump()
    }

    private fun pump() {
        if (inFlight != null) return
        val uid = queue.removeFirstOrNull() ?: return
        inFlight = uid
        buffer.reset()
        val cmd = byteArrayOf(
            CMD_GET_NOTIFICATION_ATTRIBUTES,
            (uid and 0xFF).toByte(),
            ((uid shr 8) and 0xFF).toByte(),
            ((uid shr 16) and 0xFF).toByte(),
            ((uid shr 24) and 0xFF).toByte(),
            ATTR_APP_IDENTIFIER,
            ATTR_TITLE, (TITLE_MAX and 0xFF).toByte(), ((TITLE_MAX shr 8) and 0xFF).toByte(),
        )
        if (!writeControlPoint(cmd)) {
            fail("cp-write-not-queued")
            return
        }
        handler.postDelayed(timeout, TIMEOUT_MS)
    }

    /** Result of the Control Point write. ANCS errors are 0xA0 to 0xA3. */
    fun onControlPointWritten(status: Int) {
        if (status != 0) fail("cp-status-$status")
    }

    fun onDataSource(value: ByteArray) {
        val uid = inFlight ?: return
        buffer.write(value)
        val bytes = buffer.toByteArray()
        val attrs = parse(bytes) ?: return // wait for more packets
        handler.removeCallbacks(timeout)
        val respUid = readUid(bytes)
        if (respUid != uid) {
            EventLog.write("ancs_attrs_failed", mapOf("uid" to uid, "reason" to "uid-mismatch"))
        } else {
            val appId = attrs[ATTR_APP_IDENTIFIER.toInt()] ?: ""
            val title = attrs[ATTR_TITLE.toInt()] ?: ""
            val testSeq = if (appId == BleIds.IOS_PROBE_APP_ID) TEST_TITLE.find(title)?.groupValues?.get(1)?.toIntOrNull() else null
            EventLog.write("ancs_attrs", mapOf("uid" to uid, "appId" to appId, "testSeq" to testSeq))
        }
        inFlight = null
        buffer.reset()
        pump()
    }

    /** Link dropped: UIDs are only valid within one ANCS session. */
    fun reset() {
        handler.removeCallbacks(timeout)
        queue.clear()
        inFlight = null
        buffer.reset()
    }

    private fun fail(reason: String) {
        val uid = inFlight ?: return
        handler.removeCallbacks(timeout)
        EventLog.write("ancs_attrs_failed", mapOf("uid" to uid, "reason" to reason))
        inFlight = null
        buffer.reset()
        pump()
    }

    private fun readUid(b: ByteArray): Long =
        (b[1].toLong() and 0xFF) or ((b[2].toLong() and 0xFF) shl 8) or
            ((b[3].toLong() and 0xFF) shl 16) or ((b[4].toLong() and 0xFF) shl 24)

    /** Returns both attributes once the response is complete, or null if more data is needed. */
    private fun parse(b: ByteArray): Map<Int, String>? {
        if (b.size < 5) return null
        val out = HashMap<Int, String>()
        var i = 5
        while (out.size < 2) {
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
        private const val CMD_GET_NOTIFICATION_ATTRIBUTES: Byte = 0
        private const val ATTR_APP_IDENTIFIER: Byte = 0
        private const val ATTR_TITLE: Byte = 1
        private const val TITLE_MAX = 32
        private const val TIMEOUT_MS = 5_000L
        private val TEST_TITLE = Regex("""^CB-IOS #(\d+)""")
    }
}
