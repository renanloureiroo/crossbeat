package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.CameraAction
import dev.crossbeat.protocol.v1.CameraResult
import dev.crossbeat.protocol.v1.CameraState
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.DeviceStatus
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.FindDevice
import dev.crossbeat.wear.channel.ChannelState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExtrasLogicTest {
    @Test
    fun `availability follows the negotiated capabilities`() {
        val ready = ChannelState.Ready("iPhone", "1.0", setOf(Capability.CAPABILITY_FIND_DEVICE))
        assertEquals(FeatureAvailability.AVAILABLE, featureAvailability(ready, Capability.CAPABILITY_FIND_DEVICE))
        assertEquals(FeatureAvailability.NEEDS_UPDATE, featureAvailability(ready, Capability.CAPABILITY_CAMERA))
        assertEquals(
            FeatureAvailability.OUT_OF_RANGE,
            featureAvailability(ChannelState.Handshaking, Capability.CAPABILITY_FIND_DEVICE),
        )
        assertEquals(ExtrasText.OUT_OF_RANGE, FeatureAvailability.OUT_OF_RANGE.message())
        assertEquals(ExtrasText.NEEDS_UPDATE, FeatureAvailability.NEEDS_UPDATE.message())
    }

    @Test
    fun `battery policy sends on 5 points or charger toggle`() {
        val last = DeviceStatus(battery_percent = 80, charging = false)
        assertTrue(BatteryReportPolicy.shouldSend(null, last))
        assertFalse(BatteryReportPolicy.shouldSend(last, DeviceStatus(battery_percent = 76, charging = false)))
        assertTrue(BatteryReportPolicy.shouldSend(last, DeviceStatus(battery_percent = 75, charging = false)))
        assertTrue(BatteryReportPolicy.shouldSend(last, DeviceStatus(battery_percent = 85, charging = false)))
        assertTrue(BatteryReportPolicy.shouldSend(last, DeviceStatus(battery_percent = 80, charging = true)))
    }

    @Test
    fun `camera asks to open the iPhone app`() {
        val ready = CameraState(ready = true)
        assertFalse(cameraNeedsAppOpen(null, graceElapsed = false))
        assertTrue(cameraNeedsAppOpen(null, graceElapsed = true))
        assertFalse(cameraNeedsAppOpen(ready, graceElapsed = true))
        assertTrue(
            cameraNeedsAppOpen(CameraState(last_result = CameraResult.CAMERA_RESULT_APP_NOT_ACTIVE), graceElapsed = false),
        )
        assertFalse(
            cameraNeedsAppOpen(
                CameraState(ready = true, last_result = CameraResult.CAMERA_RESULT_APP_NOT_ACTIVE),
                graceElapsed = true,
            ),
        )
    }

    @Test
    fun `camera commands carry the timer only for capture`() {
        assertEquals(10, cameraCommand(CameraAction.CAMERA_ACTION_CAPTURE, CameraTimer.TEN).camera_command?.timer_seconds)
        assertEquals(0, cameraCommand(CameraAction.CAMERA_ACTION_SWITCH, CameraTimer.TEN).camera_command?.timer_seconds)
        assertEquals(CameraTimer.THREE, CameraTimer.OFF.next())
        assertEquals(CameraTimer.OFF, CameraTimer.TEN.next())
    }

    @Test
    fun `find phone rings, stops and reverts after the timeout`() = runTest {
        val sent = mutableListOf<Envelope>()
        val controller = FindPhoneController(backgroundScope, { sent += it; true }, timeoutMs = 60_000)

        assertTrue(controller.ring())
        assertTrue(controller.ringing.value)
        assertEquals(FindDevice(ring = true), sent.last().find_device)

        advanceTimeBy(59_000)
        runCurrent()
        assertTrue(controller.ringing.value)
        advanceTimeBy(1_001)
        runCurrent()
        assertFalse(controller.ringing.value)

        controller.ring()
        controller.stop()
        assertFalse(controller.ringing.value)
        assertEquals(FindDevice(ring = false), sent.last().find_device)
    }

    @Test
    fun `find phone stays idle when the message cannot be sent`() = runTest {
        val controller = FindPhoneController(backgroundScope, { false })
        assertFalse(controller.ring())
        assertFalse(controller.ringing.value)
    }
}
