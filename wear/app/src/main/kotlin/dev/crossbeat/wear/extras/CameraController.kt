package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.CameraAction
import dev.crossbeat.protocol.v1.Envelope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The two ways the watch triggers a camera (spec 005, US3). */
enum class CameraMode {
    /** Apple's Camera app, through the AMS VolumeUp command. The default. */
    IPHONE,

    /** The camera of the Crossbeat iPhone app, through the Crossbeat channel. */
    CROSSBEAT,
}

/** What the "Câmera do iPhone" mode shows after the shutter. The watch never knows if a photo was taken. */
enum class ShutterFeedback { NONE, SENT, REJECTED }

data class CameraUi(
    val mode: CameraMode = CameraMode.IPHONE,
    val timer: CameraTimer = CameraTimer.OFF,
    /** Seconds left of the timer counted on the watch (IPHONE mode), or null. */
    val countdown: Int? = null,
    val feedback: ShutterFeedback = ShutterFeedback.NONE,
    /** CROSSBEAT mode: [CameraRemote.READY_GRACE_MS] passed since OPEN without a ready state. */
    val graceElapsed: Boolean = false,
)

/**
 * Protocol side of the "Câmera do Crossbeat" mode, as a pure state machine: given whether the
 * mode is selected, the camera capability is negotiated, the screen is visible and the iPhone
 * camera is ready, it says which commands to send (docs/protocolo.md, "Câmera").
 *
 * OPEN when the mode becomes usable. PREVIEW_ON only once the iPhone reported `ready = true`
 * (it ignores the command while its camera is not running) and while the screen is visible; it
 * is sent again every time `ready` comes back (camera switched or reopened). PREVIEW_OFF when
 * the screen is hidden, CLOSE (after PREVIEW_OFF) when the mode is left. Nothing is sent without
 * a session: the iPhone closes the camera and stops the preview by itself when the session drops,
 * and it also stops the preview when its camera stops.
 */
class CrossbeatCameraLink {
    private var opened = false
    private var previewing = false

    val isPreviewing: Boolean get() = previewing

    fun update(selected: Boolean, available: Boolean, visible: Boolean, ready: Boolean): List<CameraAction> {
        if (!available) {
            opened = false
            previewing = false
            return emptyList()
        }
        val actions = mutableListOf<CameraAction>()
        if (previewing && !(selected && visible)) {
            actions += CameraAction.CAMERA_ACTION_PREVIEW_OFF
            previewing = false
        }
        // The camera stopped on the iPhone: its preview stopped with it.
        if (previewing && !ready) previewing = false
        if (opened && !selected) {
            actions += CameraAction.CAMERA_ACTION_CLOSE
            opened = false
        }
        var justOpened = false
        if (!opened && selected) {
            actions += CameraAction.CAMERA_ACTION_OPEN
            opened = true
            justOpened = true
        }
        // Right after OPEN, [ready] is what was known before it: wait for the iPhone's answer.
        if (!previewing && selected && visible && ready && !justOpened) {
            actions += CameraAction.CAMERA_ACTION_PREVIEW_ON
            previewing = true
        }
        return actions
    }

    /** "Tentar de novo": OPEN again. The preview is asked again when the camera reports ready. */
    fun reopen(): List<CameraAction> {
        if (!opened) return emptyList()
        previewing = false
        return listOf(CameraAction.CAMERA_ACTION_OPEN)
    }
}

/**
 * Keeps only the newest preview frame: a frame is shown when its `sequence` is higher than every
 * one seen since the preview was asked for. Frames are ignored while the preview is off.
 */
class PreviewSequence {
    private var running = false
    private var highest: Long = -1

    /** PREVIEW_ON was sent: a new stream starts, with its own numbering. */
    @Synchronized
    fun start() {
        running = true
        highest = -1
    }

    /** PREVIEW_OFF was sent, the mode was left or the session ended. */
    @Synchronized
    fun stop() {
        running = false
        highest = -1
    }

    /** True if the frame numbered [sequence] (uint32) is newer than every frame accepted so far. */
    @Synchronized
    fun accept(sequence: Int): Boolean {
        val value = sequence.toLong() and 0xFFFFFFFFL
        if (!running || value <= highest) return false
        highest = value
        return true
    }

    /** True while [sequence] is still the newest accepted frame (checked after decoding). */
    @Synchronized
    fun isNewest(sequence: Int): Boolean = running && (sequence.toLong() and 0xFFFFFFFFL) == highest
}

/**
 * State of the camera screen (spec 005, US3, FR-009 and FR-010), without Android: mode, timer,
 * the countdown of the "Câmera do iPhone" mode and the commands of the "Câmera do Crossbeat" mode.
 *
 * [scope] must outlive the screen (the last commands are sent after it is gone). [sendVolumeUp]
 * writes the AMS VolumeUp command; [sendCommand] sends on the Crossbeat channel.
 * [onPreviewRequested] tells the frame receiver that PREVIEW_ON (true) or PREVIEW_OFF (false) is
 * about to be sent; [onOpening] that OPEN is about to be sent (stale camera state is dropped).
 */
class CameraController(
    private val scope: CoroutineScope,
    private val sendVolumeUp: suspend () -> Boolean,
    private val sendCommand: suspend (Envelope) -> Boolean,
    private val onPreviewRequested: (Boolean) -> Unit = {},
    private val onOpening: () -> Unit = {},
    private val tickMs: Long = 1_000L,
    private val graceMs: Long = CameraRemote.READY_GRACE_MS,
) {
    private val _ui = MutableStateFlow(CameraUi())
    val ui: StateFlow<CameraUi> = _ui

    private val link = CrossbeatCameraLink()
    private var available = false
    private var visible = false
    private var ready = false
    private var left = false
    private var previewRequested = false

    private var countdownJob: Job? = null
    private var graceJob: Job? = null

    // One consumer: commands reach the iPhone in the order they were decided.
    private val outbox = Channel<Envelope>(Channel.UNLIMITED)

    init {
        scope.launch { for (envelope in outbox) sendCommand(envelope) }
    }

    /** The camera capability of the Crossbeat session came or went. */
    fun setAvailable(available: Boolean) {
        this.available = available
        if (!available) ready = false
        sync()
    }

    /** The screen is in front and lit (resumed), or not. */
    fun setVisible(visible: Boolean) {
        this.visible = visible
        sync()
    }

    /** The iPhone reported its Crossbeat camera ready (`CameraState.ready`), or no longer ready. */
    fun setReady(ready: Boolean) {
        this.ready = ready
        sync()
    }

    fun selectMode(mode: CameraMode) {
        if (_ui.value.mode == mode) return
        cancelCountdown()
        _ui.update { it.copy(mode = mode, feedback = ShutterFeedback.NONE, graceElapsed = false) }
        sync()
    }

    fun nextTimer() {
        if (_ui.value.countdown != null) return
        _ui.update { it.copy(timer = it.timer.next()) }
    }

    /**
     * The shutter. IPHONE mode: counts the timer down here, then sends VolumeUp (a second tap
     * during the countdown cancels it). CROSSBEAT mode: sends CAPTURE; the iPhone counts the timer.
     */
    fun shutter() {
        val ui = _ui.value
        if (ui.mode == CameraMode.CROSSBEAT) {
            enqueue(cameraCommand(CameraAction.CAMERA_ACTION_CAPTURE, ui.timer))
            return
        }
        if (countdownJob?.isActive == true) {
            cancelCountdown()
            return
        }
        _ui.update { it.copy(feedback = ShutterFeedback.NONE) }
        countdownJob = scope.launch {
            for (seconds in ui.timer.seconds downTo 1) {
                _ui.update { it.copy(countdown = seconds) }
                delay(tickMs)
            }
            _ui.update { it.copy(countdown = null) }
            // Sent even when iOS did not announce VolumeUp: Camera accepts it without a player.
            val sent = sendVolumeUp()
            _ui.update { it.copy(feedback = if (sent) ShutterFeedback.SENT else ShutterFeedback.REJECTED) }
        }
    }

    fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        _ui.update { it.copy(countdown = null) }
    }

    /** CROSSBEAT mode: front/back. */
    fun switchCamera() {
        if (_ui.value.mode == CameraMode.CROSSBEAT) enqueue(cameraCommand(CameraAction.CAMERA_ACTION_SWITCH))
    }

    /** CROSSBEAT mode, "Tentar de novo": asks the iPhone to open the camera again. */
    fun retry() {
        val actions = link.reopen()
        if (actions.isEmpty()) return
        send(actions)
    }

    /** The screen is gone: stops the countdown, the preview and the Crossbeat camera. */
    fun leave() {
        if (left) return
        cancelCountdown()
        left = true
        sync()
        graceJob?.cancel()
        outbox.close()
    }

    private fun sync() {
        val selected = !left && _ui.value.mode == CameraMode.CROSSBEAT
        send(link.update(selected = selected, available = available, visible = visible && !left, ready = ready))
        if (!selected || !available) {
            graceJob?.cancel()
            if (_ui.value.graceElapsed) _ui.update { it.copy(graceElapsed = false) }
        }
    }

    private fun send(actions: List<CameraAction>) {
        for (action in actions) {
            when (action) {
                CameraAction.CAMERA_ACTION_OPEN -> {
                    // What was known about the camera is stale until the iPhone answers.
                    ready = false
                    onOpening()
                    startGrace()
                }
                CameraAction.CAMERA_ACTION_PREVIEW_ON -> notifyPreview(true)
                CameraAction.CAMERA_ACTION_PREVIEW_OFF -> notifyPreview(false)
                else -> Unit
            }
            enqueue(cameraCommand(action))
        }
        // The session dropped with the preview on: frames of the dead stream must not be shown.
        if (!link.isPreviewing && previewRequested) notifyPreview(false)
    }

    private fun notifyPreview(on: Boolean) {
        previewRequested = on
        onPreviewRequested(on)
    }

    private fun startGrace() {
        graceJob?.cancel()
        _ui.update { it.copy(graceElapsed = false) }
        graceJob = scope.launch {
            delay(graceMs)
            _ui.update { it.copy(graceElapsed = true) }
        }
    }

    private fun enqueue(envelope: Envelope) {
        outbox.trySend(envelope)
    }
}
