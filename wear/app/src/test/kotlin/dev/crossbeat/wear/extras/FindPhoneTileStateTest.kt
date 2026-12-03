package dev.crossbeat.wear.extras

import org.junit.Assert.assertEquals
import org.junit.Test

class FindPhoneTileStateTest {
    @Test
    fun `available and quiet shows the find button`() {
        assertEquals(FindPhoneTileState.Idle, findPhoneTileState(FeatureAvailability.AVAILABLE, ringing = false))
    }

    @Test
    fun `ringing shows stop, even after the session ended`() {
        FeatureAvailability.entries.forEach {
            assertEquals(it.name, FindPhoneTileState.Ringing, findPhoneTileState(it, ringing = true))
        }
        assertEquals(
            FindPhoneTileState.Ringing,
            findPhoneTileState(FeatureAvailability.AVAILABLE, ringing = true, sendFailed = true),
        )
    }

    @Test
    fun `no session is out of range`() {
        assertEquals(FindPhoneTileState.OutOfRange, findPhoneTileState(FeatureAvailability.OUT_OF_RANGE, ringing = false))
    }

    @Test
    fun `a request that did not go out is out of range`() {
        assertEquals(
            FindPhoneTileState.OutOfRange,
            findPhoneTileState(FeatureAvailability.AVAILABLE, ringing = false, sendFailed = true),
        )
    }

    @Test
    fun `an old iPhone app asks for the update`() {
        assertEquals(FindPhoneTileState.NeedsUpdate, findPhoneTileState(FeatureAvailability.NEEDS_UPDATE, ringing = false))
        assertEquals(
            FindPhoneTileState.NeedsUpdate,
            findPhoneTileState(FeatureAvailability.NEEDS_UPDATE, ringing = false, sendFailed = true),
        )
    }
}
