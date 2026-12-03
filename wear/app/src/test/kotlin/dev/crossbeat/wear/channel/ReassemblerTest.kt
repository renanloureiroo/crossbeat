package dev.crossbeat.wear.channel

import dev.crossbeat.wear.TestVectors
import dev.crossbeat.wear.hexToBytes
import dev.crossbeat.wear.toHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReassemblerTest {
    private val framing = TestVectors.json.getJSONArray("framing")

    private fun vectorFrames(i: Int): Pair<String, List<ByteArray>> {
        val v = framing.getJSONObject(i)
        val a = v.getJSONArray("frames_hex")
        return v.getString("payload_hex") to List(a.length()) { a.getString(it).hexToBytes() }
    }

    @Test
    fun reassemblesEveryFramingVectorInOrder() {
        for (i in 0 until framing.length()) {
            val (payload, frames) = vectorFrames(i)
            val r = Reassembler()
            val results = frames.map { r.accept(it, nowMs = 0) }
            results.dropLast(1).forEach { assertNull(it) }
            assertEquals(payload, results.last()!!.toHex())
            assertEquals(0, r.pendingCount)
        }
    }

    @Test
    fun acceptsChunksOutOfOrder() {
        val (payload, frames) = vectorFrames(0)
        val r = Reassembler()
        assertNull(r.accept(frames[2], 0))
        assertNull(r.accept(frames[0], 1))
        assertEquals(payload, r.accept(frames[1], 2)!!.toHex())
    }

    @Test
    fun chunkOneThenZeroStillCompletes() {
        // The old "idx = 0 restarts" rule dropped chunk 1 here (docs/protocolo.md, Framing).
        val payload = ByteArray(20) { it.toByte() }
        val frames = Framing.split(payload, msgId = 9, attMtu = 23)
        assertEquals(2, frames.size)
        val r = Reassembler()
        assertNull(r.accept(frames[1], 0))
        assertEquals(payload.toHex(), r.accept(frames[0], 1)!!.toHex())
    }

    @Test
    fun repeatedIndexRestartsTheMessage() {
        val (_, frames) = vectorFrames(0)
        val r = Reassembler()
        assertNull(r.accept(frames[0], 0))
        assertNull(r.accept(frames[1], 0))
        // idx 1 again: the sender reused the msg_id, the old chunks 0 and 1 are dropped.
        assertNull(r.accept(frames[1], 0))
        assertNull(r.accept(frames[2], 0))
        assertEquals(1, r.pendingCount)
    }

    @Test
    fun dropsIncompleteMessageAfterTimeout() {
        val (_, frames) = vectorFrames(0)
        val r = Reassembler(timeoutMs = 10_000)
        assertNull(r.accept(frames[0], 0))
        assertNull(r.accept(frames[1], 5_000))
        // 10 s after the last chunk the partial message is gone; the last chunk alone is not enough.
        assertNull(r.accept(frames[2], 15_001))
        assertEquals(1, r.pendingCount)
    }

    @Test
    fun timeoutCountsFromTheLastChunk() {
        val (payload, frames) = vectorFrames(0)
        val r = Reassembler(timeoutMs = 10_000)
        r.accept(frames[0], 0)
        r.accept(frames[1], 9_000)
        assertEquals(payload, r.accept(frames[2], 18_000)!!.toHex())
    }

    @Test
    fun reusedIdRestartsAndCompletes() {
        val (payload, frames) = vectorFrames(0)
        val r = Reassembler()
        r.accept(frames[0], 0)
        r.accept(frames[1], 0)
        // A new message with the same msg_id starts at idx 0 (already received): restart.
        assertNull(r.accept(frames[0], 1))
        assertNull(r.accept(frames[2], 2))
        assertEquals(payload, r.accept(frames[1], 3)!!.toHex())
    }

    @Test
    fun differentTotalRestartsTheMessage() {
        val small = Framing.split(ByteArray(10) { 7 }, msgId = 5, attMtu = 23) // 1 chunk
        val big = Framing.split(ByteArray(20) { 3 }, msgId = 5, attMtu = 23) // 2 chunks
        val r = Reassembler()
        assertNull(r.accept(big[0], 0))
        assertEquals(ByteArray(10) { 7 }.toHex(), r.accept(small[0], 1)!!.toHex())
        assertEquals(0, r.pendingCount)
    }

    @Test
    fun unknownVersionIsDropped() {
        val (_, frames) = vectorFrames(1)
        val bad = frames[0].copyOf().also { it[0] = 2 }
        assertNull(Reassembler().accept(bad, 0))
    }

    @Test
    fun interleavedMessagesAreKeptApart() {
        val a = Framing.split(ByteArray(30) { 1 }, msgId = 1, attMtu = 23)
        val b = Framing.split(ByteArray(30) { 2 }, msgId = 2, attMtu = 23)
        val r = Reassembler()
        assertNull(r.accept(a[0], 0))
        assertNull(r.accept(b[0], 0))
        assertNull(r.accept(a[1], 0))
        assertNull(r.accept(b[1], 0))
        assertEquals(ByteArray(30) { 1 }.toHex(), r.accept(a[2], 0)!!.toHex())
        assertEquals(ByteArray(30) { 2 }.toHex(), r.accept(b[2], 0)!!.toHex())
    }
}
