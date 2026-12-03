package dev.crossbeat.wear.channel

/**
 * GATT framing of the Crossbeat service (docs/protocolo.md, "Framing (GATT)").
 *
 * ```
 * ver (1) | flags (1) | msg_id (u16 LE) | idx (1) | total (1) | payload chunk
 * ```
 *
 * The chunk size is `ATT_MTU - 9` (3 bytes of ATT header plus the 6-byte frame header), and a
 * frame never exceeds [MAX_ATTRIBUTE_LENGTH]: Android 14+ negotiates an ATT_MTU of 517 whatever the
 * app asks for, and a write longer than 512 bytes is refused.
 */
object Framing {
    const val VERSION: Int = 1
    const val HEADER_SIZE: Int = 6
    const val ATT_OVERHEAD: Int = 3
    const val MAX_CHUNKS: Int = 255
    const val MIN_ATT_MTU: Int = 23

    /** Longest value of a GATT attribute (Bluetooth Core, Vol 3, Part F, 3.2.9). */
    const val MAX_ATTRIBUTE_LENGTH: Int = 512

    /** One parsed frame. [chunk] is a copy of the payload slice. */
    class Frame(
        val version: Int,
        val flags: Int,
        val msgId: Int,
        val index: Int,
        val total: Int,
        val chunk: ByteArray,
    )

    /** Payload bytes that fit in one frame for [attMtu]. */
    fun chunkSize(attMtu: Int): Int =
        (attMtu.coerceAtLeast(MIN_ATT_MTU) - ATT_OVERHEAD).coerceAtMost(MAX_ATTRIBUTE_LENGTH) - HEADER_SIZE

    /**
     * Splits [payload] (a serialized Envelope) into frames for [attMtu].
     * An empty payload still yields one frame. Throws [IllegalArgumentException] when the
     * message would need more than [MAX_CHUNKS] frames: the sender must split it.
     */
    fun split(payload: ByteArray, msgId: Int, attMtu: Int, flags: Int = 0): List<ByteArray> {
        require(msgId in 0..0xFFFF) { "msg_id out of range: $msgId" }
        val size = chunkSize(attMtu)
        val total = if (payload.isEmpty()) 1 else (payload.size + size - 1) / size
        require(total <= MAX_CHUNKS) { "message needs $total chunks (max $MAX_CHUNKS)" }
        return List(total) { idx ->
            val start = idx * size
            val end = minOf(start + size, payload.size)
            val frame = ByteArray(HEADER_SIZE + (end - start))
            frame[0] = VERSION.toByte()
            frame[1] = flags.toByte()
            frame[2] = (msgId and 0xFF).toByte()
            frame[3] = ((msgId shr 8) and 0xFF).toByte()
            frame[4] = idx.toByte()
            frame[5] = total.toByte()
            payload.copyInto(frame, HEADER_SIZE, start, end)
            frame
        }
    }

    /** Parses a frame header. Returns null when the frame is too short or malformed. */
    fun parse(frame: ByteArray): Frame? {
        if (frame.size < HEADER_SIZE) return null
        val total = frame[5].toInt() and 0xFF
        val index = frame[4].toInt() and 0xFF
        if (total == 0 || index >= total) return null
        return Frame(
            version = frame[0].toInt() and 0xFF,
            flags = frame[1].toInt() and 0xFF,
            msgId = (frame[2].toInt() and 0xFF) or ((frame[3].toInt() and 0xFF) shl 8),
            index = index,
            total = total,
            chunk = frame.copyOfRange(HEADER_SIZE, frame.size),
        )
    }
}
