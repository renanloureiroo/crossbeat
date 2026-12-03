package dev.crossbeat.wear.extras

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.crossbeat.protocol.v1.CameraAction
import dev.crossbeat.protocol.v1.CameraCommand
import dev.crossbeat.protocol.v1.CameraPreview
import dev.crossbeat.protocol.v1.CameraResult
import dev.crossbeat.protocol.v1.CameraState
import dev.crossbeat.protocol.v1.Envelope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * What the iPhone sent about its Crossbeat camera: the last [CameraState] (null until the first
 * one after OPEN) and the newest live preview frame (null while the preview is off).
 */
object CameraRemote {
    /** How long the watch waits for `ready` before asking the user to open the iPhone app. */
    const val READY_GRACE_MS = 5_000L

    private val _state = MutableStateFlow<CameraState?>(null)
    val state: StateFlow<CameraState?> = _state

    private val sequence = PreviewSequence()
    private val _preview = MutableStateFlow<Bitmap?>(null)

    /** Newest decoded preview frame (FR-010). */
    val preview: StateFlow<Bitmap?> = _preview

    fun update(state: CameraState) {
        _state.value = state
    }

    /** OPEN is about to be sent, or the session ended: nothing known about the camera. */
    fun clear() {
        _state.value = null
        previewRequested(false)
    }

    /** PREVIEW_ON (true) or PREVIEW_OFF (false) is about to be sent. */
    fun previewRequested(on: Boolean) {
        if (on) sequence.start() else sequence.stop()
        _preview.value = null
    }

    /**
     * A preview frame arrived. Older frames and frames outside a preview are dropped; the JPEG is
     * decoded off the main thread and shown only if no newer frame arrived meanwhile.
     */
    fun onPreview(frame: CameraPreview, scope: CoroutineScope) {
        if (!sequence.accept(frame.sequence)) return
        scope.launch(Dispatchers.Default) {
            val bytes = frame.jpeg.toByteArray()
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@launch
            if (sequence.isNewest(frame.sequence)) _preview.value = bitmap
        }
    }
}

enum class CameraTimer(val seconds: Int) {
    OFF(0),
    THREE(3),
    TEN(10);

    fun next(): CameraTimer = entries[(ordinal + 1) % entries.size]
}

/** iOS only allows the camera in the foreground (spec 005, US3 scenario 3). */
fun cameraNeedsAppOpen(state: CameraState?, graceElapsed: Boolean): Boolean {
    if (state?.ready == true) return false
    return state?.last_result == CameraResult.CAMERA_RESULT_APP_NOT_ACTIVE || graceElapsed
}

fun cameraCommand(action: CameraAction, timer: CameraTimer = CameraTimer.OFF): Envelope =
    Envelope(
        camera_command = CameraCommand(
            action = action,
            timer_seconds = if (action == CameraAction.CAMERA_ACTION_CAPTURE) timer.seconds else 0,
        ),
    )
