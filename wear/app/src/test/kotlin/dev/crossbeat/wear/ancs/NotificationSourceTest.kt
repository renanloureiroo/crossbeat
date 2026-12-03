package dev.crossbeat.wear.ancs

import dev.crossbeat.wear.bytes
import dev.crossbeat.wear.toHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSourceTest {
    @Test
    fun parsesAddedEvent() {
        // Added, flags Important|PositiveAction|NegativeAction, Social, count 3, uid 0x01020304
        val e = NotificationSourceEvent.parse(bytes(0, 0x1A, 4, 3, 0x04, 0x03, 0x02, 0x01))!!
        assertEquals(Ancs.EVENT_ADDED, e.eventId)
        assertEquals(AncsCategory.Social, e.category)
        assertEquals(3, e.categoryCount)
        assertEquals(0x01020304, e.uid)
        assertTrue(e.hasPositiveAction)
        assertTrue(e.hasNegativeAction)
        assertFalse(e.isSilent)
        assertFalse(e.isPreExisting)
        assertFalse(e.isRemoved)
    }

    @Test
    fun parsesFlagsAndRemoved() {
        val e = NotificationSourceEvent.parse(bytes(2, 0x05, 1, 0, 0xFF, 0xFF, 0xFF, 0xFF))!!
        assertTrue(e.isRemoved)
        assertTrue(e.isSilent)
        assertTrue(e.isPreExisting)
        assertEquals(AncsCategory.IncomingCall, e.category)
        assertEquals(0xFFFFFFFFL, e.uidLong)
    }

    @Test
    fun unknownCategoryIsOther() {
        val e = NotificationSourceEvent.parse(bytes(0, 0, 200, 0, 1, 0, 0, 0))!!
        assertEquals(AncsCategory.Other, e.category)
    }

    @Test
    fun rejectsShortOrUnknownPackets() {
        assertNull(NotificationSourceEvent.parse(bytes(0, 0, 0, 0, 1, 0, 0)))
        assertNull(NotificationSourceEvent.parse(bytes(3, 0, 0, 0, 1, 0, 0, 0)))
    }

    @Test
    fun encodesGetNotificationAttributes() {
        val cmd = AncsCommands.getNotificationAttributes(0x0A0B0C0D)
        // cmd 0, uid LE, AppIdentifier, Title 64, Subtitle 64, Message 256, Positive, Negative
        assertEquals("000d0c0b0a" + "00" + "014000" + "024000" + "030001" + "06" + "07", cmd.toHex())
    }

    @Test
    fun encodesGetAppAttributes() {
        assertEquals("01" + "636f6d2e61" + "00" + "00", AncsCommands.getAppAttributes("com.a").toHex())
    }

    @Test
    fun encodesPerformAction() {
        assertEquals("020100000000", AncsCommands.performNotificationAction(1, AncsAction.Positive).toHex())
        assertEquals("02ffffffff01", AncsCommands.performNotificationAction(-1, AncsAction.Negative).toHex())
    }
}
