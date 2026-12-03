package dev.crossbeat.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Opening the call screen settings must never crash the app when a screen is missing (Wear OS). */
class PermissionsTest {
    @Test
    fun `falls back to the next screen when one is missing`() {
        val tried = mutableListOf<String>()
        val opened = Permissions.firstLaunched(listOf("full-screen", "notifications", "details")) {
            tried += it
            if (it == "full-screen") throw IllegalStateException("no activity")
        }
        assertEquals("notifications", opened)
        assertEquals(listOf("full-screen", "notifications"), tried)
    }

    @Test
    fun `returns null when no screen can be opened`() {
        assertNull(Permissions.firstLaunched(listOf("a", "b")) { throw IllegalStateException("no activity") })
    }
}
