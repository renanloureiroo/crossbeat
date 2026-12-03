package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.AppInfo
import dev.crossbeat.protocol.v1.NotificationFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterStateTest {
    private val base = FilterState(seen = mapOf("com.whatsapp" to "WhatsApp"))

    @Test
    fun `new app changes the state and the catalog`() {
        assertTrue(base.wouldChange("com.slack", "Slack"))
        val next = base.withSeen("com.slack", "Slack")
        assertEquals(mapOf("com.whatsapp" to "WhatsApp", "com.slack" to "Slack"), next.seen)
        assertEquals(
            listOf(AppInfo("com.slack", "Slack"), AppInfo("com.whatsapp", "WhatsApp")),
            next.toCatalog().apps,
        )
    }

    @Test
    fun `catalog carries the muted state, including muted apps never seen`() {
        val state = base.withMuted("com.whatsapp", true).withMuted("com.apple.MobileSMS", true)
        assertEquals(
            listOf(
                AppInfo("com.apple.MobileSMS", "", muted = true),
                AppInfo("com.whatsapp", "WhatsApp", muted = true),
            ),
            state.toCatalog().apps,
        )
    }

    @Test
    fun `seeing a known app with the same or a blank name is not a change`() {
        assertFalse(base.wouldChange("com.whatsapp", "WhatsApp"))
        assertSame(base, base.withSeen("com.whatsapp", "WhatsApp"))
        assertSame(base, base.withSeen("com.whatsapp", ""))
        assertSame(base, base.withSeen("", "Nothing"))
    }

    @Test
    fun `renamed app is a change`() {
        val next = base.withSeen("com.whatsapp", "WhatsApp Business")
        assertEquals("WhatsApp Business", next.seen["com.whatsapp"])
    }

    @Test
    fun `mute and unmute`() {
        val muted = base.withMuted("com.whatsapp", true)
        assertTrue(muted.isMuted("com.whatsapp"))
        assertSame(muted, muted.withMuted("com.whatsapp", true))
        val unmuted = muted.withMuted("com.whatsapp", false)
        assertFalse(unmuted.isMuted("com.whatsapp"))
        assertEquals(base, unmuted)
    }

    @Test
    fun `notification filter replaces the muted set and keeps unknown apps`() {
        val state = base.withMuted("com.whatsapp", true)
        val next = state.applying(NotificationFilter(muted_app_ids = listOf("com.never.seen", " ", "com.slack ")))
        assertEquals(setOf("com.never.seen", "com.slack"), next.muted)
        assertFalse(next.isMuted("com.whatsapp"))
        assertEquals(base.seen, next.seen)
    }

    @Test
    fun `same notification filter is not a change`() {
        val state = base.withMuted("com.whatsapp", true)
        assertSame(state, state.applying(NotificationFilter(muted_app_ids = listOf("com.whatsapp"))))
    }

    @Test
    fun `entries include muted apps never seen, sorted by name`() {
        val state = FilterState(
            seen = mapOf("b" to "beta", "a" to "Alpha", "c" to ""),
            muted = setOf("b", "z.unknown"),
        )
        assertEquals(
            listOf(
                AppEntry("a", "Alpha", muted = false),
                AppEntry("b", "beta", muted = true),
                AppEntry("c", "c", muted = false),
                AppEntry("z.unknown", "z.unknown", muted = true),
            ),
            state.entries(),
        )
    }

    @Test
    fun `seen codec round trip`() {
        val seen = mapOf("com.whatsapp" to "WhatsApp", "com.apple.MobileSMS" to "Mensagens")
        assertEquals(seen, FilterStateCodec.decodeSeen(FilterStateCodec.encodeSeen(seen)))
        assertEquals(emptyMap<String, String>(), FilterStateCodec.decodeSeen(null))
        assertEquals(emptyMap<String, String>(), FilterStateCodec.decodeSeen("not base64 !"))
    }
}
