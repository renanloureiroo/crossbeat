package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.CameraAction
import dev.crossbeat.protocol.v1.Envelope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Camera screen rules (spec 005, US3, FR-009 and FR-010). */
@OptIn(ExperimentalCoroutinesApi::class)
class CameraControllerTest {
    private class Fixture(scope: TestScope, var volumeUpAccepted: Boolean = true) {
        var volumeUps = 0
        val commands = mutableListOf<Envelope>()
        val previewRequests = mutableListOf<Boolean>()
        var openings = 0
        val controller = CameraController(
            scope = scope.backgroundScope,
            sendVolumeUp = { volumeUps++; volumeUpAccepted },
            sendCommand = { commands += it; true },
            onPreviewRequested = { previewRequests += it },
            onOpening = { openings++ },
        )

        val actions: List<CameraAction> get() = commands.map { it.camera_command!!.action }
    }

    private val open = CameraAction.CAMERA_ACTION_OPEN
    private val close = CameraAction.CAMERA_ACTION_CLOSE
    private val previewOn = CameraAction.CAMERA_ACTION_PREVIEW_ON
    private val previewOff = CameraAction.CAMERA_ACTION_PREVIEW_OFF

    @Test
    fun `the screen opens in the iPhone camera mode and sends nothing`() = runTest {
        val f = Fixture(this)
        f.controller.setAvailable(true)
        f.controller.setVisible(true)
        runCurrent()

        assertEquals(CameraUi(mode = CameraMode.IPHONE), f.controller.ui.value)
        assertTrue(f.commands.isEmpty())
        assertEquals(0, f.volumeUps)

        f.controller.leave()
        runCurrent()
        assertTrue("no OPEN or CLOSE outside the Crossbeat mode", f.commands.isEmpty())
    }

    @Test
    fun `without a timer the shutter sends VolumeUp at once`() = runTest {
        val f = Fixture(this)
        f.controller.shutter()
        runCurrent()

        assertEquals(1, f.volumeUps)
        assertNull(f.controller.ui.value.countdown)
        assertEquals(ShutterFeedback.SENT, f.controller.ui.value.feedback)
        assertTrue("the native mode never uses the Crossbeat channel", f.commands.isEmpty())
    }

    @Test
    fun `the timer counts down on the watch and then sends VolumeUp`() = runTest {
        val f = Fixture(this)
        f.controller.nextTimer()
        assertEquals(CameraTimer.THREE, f.controller.ui.value.timer)

        f.controller.shutter()
        runCurrent()
        assertEquals(3, f.controller.ui.value.countdown)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, f.controller.ui.value.countdown)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, f.controller.ui.value.countdown)
        assertEquals(0, f.volumeUps)

        advanceTimeBy(1_000)
        runCurrent()
        assertNull(f.controller.ui.value.countdown)
        assertEquals(1, f.volumeUps)
        assertEquals(ShutterFeedback.SENT, f.controller.ui.value.feedback)
    }

    @Test
    fun `a second tap cancels the countdown`() = runTest {
        val f = Fixture(this)
        f.controller.nextTimer()
        f.controller.shutter()
        advanceTimeBy(1_500)
        f.controller.shutter()
        advanceTimeBy(10_000)
        runCurrent()

        assertNull(f.controller.ui.value.countdown)
        assertEquals(0, f.volumeUps)
        assertEquals(ShutterFeedback.NONE, f.controller.ui.value.feedback)
    }

    @Test
    fun `a refused command is reported and cleared by the next attempt`() = runTest {
        val f = Fixture(this, volumeUpAccepted = false)
        f.controller.shutter()
        runCurrent()
        assertEquals(ShutterFeedback.REJECTED, f.controller.ui.value.feedback)

        f.volumeUpAccepted = true
        f.controller.shutter()
        runCurrent()
        assertEquals(ShutterFeedback.SENT, f.controller.ui.value.feedback)

        f.controller.selectMode(CameraMode.CROSSBEAT)
        assertEquals(ShutterFeedback.NONE, f.controller.ui.value.feedback)
    }

    @Test
    fun `OPEN and CLOSE are sent only for the Crossbeat mode`() = runTest {
        val f = Fixture(this)
        f.controller.setAvailable(true)
        f.controller.setVisible(true)
        runCurrent()
        assertTrue(f.commands.isEmpty())

        f.controller.selectMode(CameraMode.CROSSBEAT)
        runCurrent()
        assertEquals("the preview waits for the camera", listOf(open), f.actions)
        assertEquals(1, f.openings)
        f.controller.setReady(true)
        runCurrent()
        assertEquals(listOf(open, previewOn), f.actions)

        f.controller.selectMode(CameraMode.IPHONE)
        runCurrent()
        assertEquals(listOf(open, previewOn, previewOff, close), f.actions)

        f.controller.leave()
        runCurrent()
        assertEquals("already closed", 4, f.commands.size)
    }

    @Test
    fun `the preview follows the visibility of the screen`() = runTest {
        val f = Fixture(this)
        f.controller.setAvailable(true)
        f.controller.selectMode(CameraMode.CROSSBEAT)
        f.controller.setReady(true)
        runCurrent()
        assertEquals("hidden: camera open, no preview", listOf(open), f.actions)

        f.controller.setVisible(true)
        f.controller.setVisible(false) // background or ambient
        f.controller.setVisible(true)
        runCurrent()
        assertEquals(listOf(open, previewOn, previewOff, previewOn), f.actions)
        assertEquals(listOf(true, false, true), f.previewRequests)

        f.controller.leave()
        runCurrent()
        assertEquals(listOf(previewOff, close), f.actions.takeLast(2))
        assertEquals(false, f.previewRequests.last())
    }

    @Test
    fun `the Crossbeat camera opens when the session arrives and forgets it when it drops`() = runTest {
        val f = Fixture(this)
        f.controller.setVisible(true)
        f.controller.selectMode(CameraMode.CROSSBEAT)
        runCurrent()
        assertTrue("no session yet", f.commands.isEmpty())

        f.controller.setAvailable(true)
        f.controller.setReady(true)
        runCurrent()
        assertEquals(listOf(open, previewOn), f.actions)

        f.controller.setAvailable(false)
        runCurrent()
        assertEquals("nothing can be sent without a session", 2, f.commands.size)
        assertEquals(listOf(true, false), f.previewRequests)

        f.controller.setAvailable(true)
        runCurrent()
        assertEquals("a new OPEN, and the preview waits for ready again", listOf(open, previewOn, open), f.actions)
        f.controller.setReady(true)
        runCurrent()
        assertEquals(listOf(open, previewOn, open, previewOn), f.actions)
    }

    @Test
    fun `PREVIEW_ON is sent each time the iPhone camera becomes ready`() = runTest {
        val f = Fixture(this)
        f.controller.setAvailable(true)
        f.controller.setVisible(true)
        f.controller.selectMode(CameraMode.CROSSBEAT)
        runCurrent()
        assertEquals("the iPhone ignores PREVIEW_ON while its camera is not running", listOf(open), f.actions)

        f.controller.setReady(true)
        f.controller.setReady(true) // a CameraState repeated: nothing new
        runCurrent()
        assertEquals(listOf(open, previewOn), f.actions)

        // Camera switched on the iPhone: ready goes false, then true again.
        f.controller.setReady(false)
        runCurrent()
        assertEquals("no PREVIEW_OFF: the iPhone stopped the preview with its camera", 2, f.commands.size)
        assertEquals(listOf(true, false), f.previewRequests)
        f.controller.setReady(true)
        runCurrent()
        assertEquals(listOf(open, previewOn, previewOn), f.actions)
        assertEquals(listOf(true, false, true), f.previewRequests)

        // Ready in the iPhone mode means nothing.
        f.controller.selectMode(CameraMode.IPHONE)
        f.controller.setReady(false)
        f.controller.setReady(true)
        runCurrent()
        assertEquals(listOf(previewOff, close), f.actions.takeLast(2))
    }

    @Test
    fun `capture, switch and retry in the Crossbeat mode`() = runTest {
        val f = Fixture(this)
        f.controller.setAvailable(true)
        f.controller.setVisible(true)
        f.controller.nextTimer()
        f.controller.selectMode(CameraMode.CROSSBEAT)
        f.controller.setReady(true)
        f.controller.shutter()
        f.controller.switchCamera()
        runCurrent()

        assertEquals(0, f.volumeUps)
        val capture = f.commands[2].camera_command!!
        assertEquals(CameraAction.CAMERA_ACTION_CAPTURE, capture.action)
        assertEquals("the iPhone counts the timer in this mode", 3, capture.timer_seconds)
        assertEquals(CameraAction.CAMERA_ACTION_SWITCH, f.actions[3])

        f.controller.retry()
        runCurrent()
        assertEquals("OPEN again; the preview waits for ready", open, f.actions.last())
        assertEquals(5, f.commands.size)
        assertEquals(2, f.openings)
        f.controller.setReady(true)
        runCurrent()
        assertEquals(previewOn, f.actions.last())
    }

    @Test
    fun `the grace period asks for the iPhone app only in the Crossbeat mode`() = runTest {
        val f = Fixture(this)
        f.controller.setAvailable(true)
        f.controller.selectMode(CameraMode.CROSSBEAT)
        advanceTimeBy(CameraRemote.READY_GRACE_MS - 1)
        runCurrent()
        assertFalse(f.controller.ui.value.graceElapsed)
        advanceTimeBy(2)
        runCurrent()
        assertTrue(f.controller.ui.value.graceElapsed)

        f.controller.selectMode(CameraMode.IPHONE)
        assertFalse(f.controller.ui.value.graceElapsed)
    }

    @Test
    fun `only the newest preview frame is kept`() {
        val sequence = PreviewSequence()
        assertFalse("no preview asked", sequence.accept(1))

        sequence.start()
        assertTrue(sequence.accept(5))
        assertFalse("older frame", sequence.accept(4))
        assertFalse("same frame again", sequence.accept(5))
        assertTrue(sequence.accept(6))
        assertTrue(sequence.isNewest(6))
        assertFalse(sequence.isNewest(5))

        // uint32 on the wire: values over Int.MAX_VALUE arrive as negative Ints.
        assertTrue(sequence.accept(-1))
        assertFalse(sequence.accept(7))
    }

    @Test
    fun `preview numbering restarts with a new PREVIEW_ON and stops with the session`() {
        val sequence = PreviewSequence()
        sequence.start()
        assertTrue(sequence.accept(100))

        sequence.start() // new PREVIEW_ON: the iPhone numbers from the start again
        assertTrue(sequence.accept(1))
        assertFalse(sequence.isNewest(100))

        sequence.stop() // PREVIEW_OFF, mode left or session ended
        assertFalse(sequence.accept(2))
        assertFalse(sequence.isNewest(1))
    }

    @Test
    fun `the Crossbeat camera link is a pure state machine`() {
        val link = CrossbeatCameraLink()
        fun update(selected: Boolean, visible: Boolean, ready: Boolean) =
            link.update(selected = selected, available = true, visible = visible, ready = ready)

        assertEquals(emptyList<CameraAction>(), update(selected = false, visible = true, ready = true))
        assertEquals(listOf(open), update(selected = true, visible = true, ready = false))
        assertEquals(listOf(previewOn), update(selected = true, visible = true, ready = true))
        assertEquals(emptyList<CameraAction>(), update(selected = true, visible = true, ready = true))
        assertEquals(listOf(previewOff), update(selected = true, visible = false, ready = true))
        assertEquals(listOf(close), update(selected = false, visible = false, ready = true))
        assertEquals(emptyList<CameraAction>(), link.reopen())
    }
}
