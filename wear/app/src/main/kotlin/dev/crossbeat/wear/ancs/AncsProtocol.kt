package dev.crossbeat.wear.ancs

/**
 * Wire format of the Apple Notification Center Service (ANCS specification, docs/protocolo.md).
 * Pure Kotlin so it is unit tested on the JVM.
 */
object Ancs {
    // EventID
    const val EVENT_ADDED = 0
    const val EVENT_MODIFIED = 1
    const val EVENT_REMOVED = 2

    // EventFlags
    const val FLAG_SILENT = 1 shl 0
    const val FLAG_IMPORTANT = 1 shl 1
    const val FLAG_PRE_EXISTING = 1 shl 2
    const val FLAG_POSITIVE_ACTION = 1 shl 3
    const val FLAG_NEGATIVE_ACTION = 1 shl 4

    // CommandID
    const val CMD_GET_NOTIFICATION_ATTRIBUTES = 0
    const val CMD_GET_APP_ATTRIBUTES = 1
    const val CMD_PERFORM_NOTIFICATION_ACTION = 2

    // NotificationAttributeID
    const val ATTR_APP_IDENTIFIER = 0
    const val ATTR_TITLE = 1
    const val ATTR_SUBTITLE = 2
    const val ATTR_MESSAGE = 3
    const val ATTR_MESSAGE_SIZE = 4
    const val ATTR_DATE = 5
    const val ATTR_POSITIVE_ACTION_LABEL = 6
    const val ATTR_NEGATIVE_ACTION_LABEL = 7

    // AppAttributeID
    const val APP_ATTR_DISPLAY_NAME = 0

    // Control Point errors (ATT error codes)
    const val ERROR_UNKNOWN_COMMAND = 0xA0
    const val ERROR_INVALID_COMMAND = 0xA1
    const val ERROR_INVALID_PARAMETER = 0xA2
    const val ERROR_ACTION_FAILED = 0xA3

    /** Limits of the spec (FR-005): title and subtitle 64 bytes, message 256 bytes. */
    const val TITLE_MAX = 64
    const val SUBTITLE_MAX = 64
    const val MESSAGE_MAX = 256

    /** Attributes requested for every Added/Modified notification, in order. */
    val NOTIFICATION_ATTRIBUTES: List<AttributeRequest> = listOf(
        AttributeRequest(ATTR_APP_IDENTIFIER),
        AttributeRequest(ATTR_TITLE, TITLE_MAX),
        AttributeRequest(ATTR_SUBTITLE, SUBTITLE_MAX),
        AttributeRequest(ATTR_MESSAGE, MESSAGE_MAX),
        // Action labels take no length parameter (only Title, Subtitle and Message do).
        AttributeRequest(ATTR_POSITIVE_ACTION_LABEL),
        AttributeRequest(ATTR_NEGATIVE_ACTION_LABEL),
    )
}

enum class AncsCategory(val id: Int) {
    Other(0),
    IncomingCall(1),
    MissedCall(2),
    Voicemail(3),
    Social(4),
    Schedule(5),
    Email(6),
    News(7),
    HealthAndFitness(8),
    BusinessAndFinance(9),
    Location(10),
    Entertainment(11),
    ;

    companion object {
        fun of(id: Int): AncsCategory = entries.firstOrNull { it.id == id } ?: Other
    }
}

enum class AncsAction(val id: Int) { Positive(0), Negative(1) }

/** One attribute to request. [maxLength] must be set for Title, Subtitle and Message, and only for them. */
data class AttributeRequest(val id: Int, val maxLength: Int? = null)

/** A Notification Source packet (8 bytes). [uid] holds the unsigned 32-bit NotificationUID. */
data class NotificationSourceEvent(
    val eventId: Int,
    val flags: Int,
    val category: AncsCategory,
    val categoryCount: Int,
    val uid: Int,
) {
    val isRemoved: Boolean get() = eventId == Ancs.EVENT_REMOVED
    val isSilent: Boolean get() = flags and Ancs.FLAG_SILENT != 0
    val isPreExisting: Boolean get() = flags and Ancs.FLAG_PRE_EXISTING != 0
    val hasPositiveAction: Boolean get() = flags and Ancs.FLAG_POSITIVE_ACTION != 0
    val hasNegativeAction: Boolean get() = flags and Ancs.FLAG_NEGATIVE_ACTION != 0

    /** Unsigned UID for logs. */
    val uidLong: Long get() = uid.toLong() and 0xFFFF_FFFFL

    companion object {
        const val SIZE = 8

        /** Parses a Notification Source value; null if it is shorter than 8 bytes or the event is unknown. */
        fun parse(value: ByteArray): NotificationSourceEvent? {
            if (value.size < SIZE) return null
            val eventId = value[0].toInt() and 0xFF
            if (eventId > Ancs.EVENT_REMOVED) return null
            return NotificationSourceEvent(
                eventId = eventId,
                flags = value[1].toInt() and 0xFF,
                category = AncsCategory.of(value[2].toInt() and 0xFF),
                categoryCount = value[3].toInt() and 0xFF,
                uid = readU32(value, 4),
            )
        }
    }
}

/** Builders for the Control Point commands. */
object AncsCommands {
    fun getNotificationAttributes(uid: Int, attributes: List<AttributeRequest> = Ancs.NOTIFICATION_ATTRIBUTES): ByteArray {
        val out = ArrayList<Byte>(5 + attributes.size * 3)
        out += Ancs.CMD_GET_NOTIFICATION_ATTRIBUTES.toByte()
        writeU32(out, uid)
        for (a in attributes) {
            out += a.id.toByte()
            a.maxLength?.let {
                out += (it and 0xFF).toByte()
                out += ((it shr 8) and 0xFF).toByte()
            }
        }
        return out.toByteArray()
    }

    fun getAppAttributes(appId: String, attributeIds: List<Int> = listOf(Ancs.APP_ATTR_DISPLAY_NAME)): ByteArray {
        val id = appId.toByteArray(Charsets.UTF_8)
        val out = ByteArray(1 + id.size + 1 + attributeIds.size)
        out[0] = Ancs.CMD_GET_APP_ATTRIBUTES.toByte()
        id.copyInto(out, 1)
        out[1 + id.size] = 0
        attributeIds.forEachIndexed { i, a -> out[2 + id.size + i] = a.toByte() }
        return out
    }

    fun performNotificationAction(uid: Int, action: AncsAction): ByteArray {
        val out = ArrayList<Byte>(6)
        out += Ancs.CMD_PERFORM_NOTIFICATION_ACTION.toByte()
        writeU32(out, uid)
        out += action.id.toByte()
        return out.toByteArray()
    }

    private fun writeU32(out: MutableList<Byte>, v: Int) {
        out += (v and 0xFF).toByte()
        out += ((v ushr 8) and 0xFF).toByte()
        out += ((v ushr 16) and 0xFF).toByte()
        out += ((v ushr 24) and 0xFF).toByte()
    }
}

internal fun readU32(b: ByteArray, offset: Int): Int =
    (b[offset].toInt() and 0xFF) or
        ((b[offset + 1].toInt() and 0xFF) shl 8) or
        ((b[offset + 2].toInt() and 0xFF) shl 16) or
        ((b[offset + 3].toInt() and 0xFF) shl 24)
