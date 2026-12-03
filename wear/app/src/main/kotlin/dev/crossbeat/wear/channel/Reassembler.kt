package dev.crossbeat.wear.channel

import java.io.ByteArrayOutputStream

/**
 * Rebuilds messages from frames (docs/protocolo.md, "Framing (GATT)"):
 *
 * - reassembly per `msg_id`, chunks accepted out of order;
 * - an incomplete message is dropped after [timeoutMs] without a new chunk;
 * - a frame with the same `msg_id` restarts it (the sender reused the id) only when its `total`
 *   differs from the one in progress or its `idx` was already received;
 * - frames with an unknown `ver` are dropped.
 *
 * Not thread-safe; the owner serializes calls. Time is injected for tests.
 */
class Reassembler(private val timeoutMs: Long = DEFAULT_TIMEOUT_MS) {
    private class Partial(val total: Int, var lastChunkAt: Long) {
        val chunks = arrayOfNulls<ByteArray>(total)
        var received = 0
    }

    private val partials = HashMap<Int, Partial>()

    /** Number of messages being reassembled (for tests and diagnostics). */
    val pendingCount: Int get() = partials.size

    /** Feeds one frame. Returns the complete payload when [frame] finishes a message. */
    fun accept(frame: ByteArray, nowMs: Long): ByteArray? {
        purge(nowMs)
        val f = Framing.parse(frame) ?: return null
        if (f.version != Framing.VERSION) return null

        var partial = partials[f.msgId]
        val restart = partial != null &&
            (partial.total != f.total || partial.chunks[f.index] != null)
        if (partial == null || restart) {
            partial = Partial(f.total, nowMs)
            partials[f.msgId] = partial
        }
        partial.chunks[f.index] = f.chunk
        partial.received++
        partial.lastChunkAt = nowMs

        if (partial.received < partial.total) return null
        partials.remove(f.msgId)
        val out = ByteArrayOutputStream()
        partial.chunks.forEach { out.write(it!!) }
        return out.toByteArray()
    }

    /** Drops reassemblies idle for longer than the timeout. */
    fun purge(nowMs: Long) {
        partials.entries.removeAll { nowMs - it.value.lastChunkAt > timeoutMs }
    }

    fun clear() = partials.clear()

    companion object {
        const val DEFAULT_TIMEOUT_MS: Long = 10_000
    }
}
