package dev.crossbeat.wear.channel

import dev.crossbeat.wear.TestVectors
import dev.crossbeat.wear.hexToBytes
import dev.crossbeat.wear.toHex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class FramingTest {
    private val framing = TestVectors.json.getJSONArray("framing")

    @Test
    fun splitMatchesEveryFramingVector() {
        for (i in 0 until framing.length()) {
            val v = framing.getJSONObject(i)
            val frames = Framing.split(
                payload = v.getString("payload_hex").hexToBytes(),
                msgId = v.getInt("msg_id"),
                attMtu = v.getInt("att_mtu"),
                flags = v.getInt("flags"),
            )
            val expected = v.getJSONArray("frames_hex").let { a -> List(a.length()) { a.getString(it) } }
            assertEquals(v.getString("name"), expected, frames.map { it.toHex() })
        }
    }

    @Test
    fun chunkSizeIsMtuMinusNine() {
        assertEquals(14, Framing.chunkSize(23))
        assertEquals(238, Framing.chunkSize(247))
        // Below the BLE minimum the minimum is assumed.
        assertEquals(14, Framing.chunkSize(10))
    }

    @Test
    fun framesNeverExceedTheLongestAttributeValue() {
        // Android 14+ always negotiates 517; a 514-byte write would be refused.
        assertEquals(506, Framing.chunkSize(515))
        assertEquals(506, Framing.chunkSize(517))
        assertEquals(506, Framing.chunkSize(527))
        val frames = Framing.split(ByteArray(4000) { it.toByte() }, msgId = 1, attMtu = 517)
        assertEquals(8, frames.size)
        assertEquals(512, frames.maxOf { it.size })
    }

    @Test
    fun emptyPayloadIsOneFrame() {
        val frames = Framing.split(ByteArray(0), msgId = 7, attMtu = 23)
        assertEquals(listOf("010007000001"), frames.map { it.toHex() })
    }

    @Test
    fun moreThan255ChunksIsRejected() {
        val size = Framing.chunkSize(23)
        Framing.split(ByteArray(size * 255), msgId = 1, attMtu = 23) // fits exactly
        assertThrows(IllegalArgumentException::class.java) {
            Framing.split(ByteArray(size * 255 + 1), msgId = 1, attMtu = 23)
        }
    }

    @Test
    fun parseReadsHeader() {
        val f = Framing.parse("0100020101031a04".hexToBytes())!!
        assertEquals(1, f.version)
        assertEquals(0x0102, f.msgId)
        assertEquals(1, f.index)
        assertEquals(3, f.total)
        assertArrayEquals("1a04".hexToBytes(), f.chunk)
    }

    @Test
    fun parseRejectsMalformedFrames() {
        assertNull(Framing.parse("0100".hexToBytes()))
        assertNull(Framing.parse("010000000000".hexToBytes())) // total 0
        assertNull(Framing.parse("010000000302".hexToBytes())) // idx >= total
    }
}
