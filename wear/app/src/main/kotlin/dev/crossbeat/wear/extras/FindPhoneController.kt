package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.protocol.v1.FindDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * "Buscar iPhone" state. Lives in the process (not in the screen) so the button stays right
 * when the user leaves and comes back. The iPhone rings for at most 60 s (FR-001), so the
 * button reverts by itself after [timeoutMs].
 */
class FindPhoneController(
    private val scope: CoroutineScope,
    private val send: suspend (Envelope) -> Boolean,
    private val timeoutMs: Long = RING_TIMEOUT_MS,
) {
    private val _ringing = MutableStateFlow(false)
    val ringing: StateFlow<Boolean> = _ringing

    private var timeout: Job? = null

    /** Asks the iPhone to ring. Returns false if the message could not be sent. */
    suspend fun ring(): Boolean {
        if (!send(Envelope(find_device = FindDevice(ring = true)))) return false
        synchronized(this) {
            timeout?.cancel()
            _ringing.value = true
            timeout = scope.launch {
                delay(timeoutMs)
                _ringing.value = false
            }
        }
        return true
    }

    /** Asks the iPhone to stop. The local state reverts even if the message fails. */
    suspend fun stop(): Boolean {
        reset()
        return send(Envelope(find_device = FindDevice(ring = false)))
    }

    /** Reverts the local state without telling the iPhone (it stopped, or the link dropped). */
    fun reset() {
        synchronized(this) {
            timeout?.cancel()
            timeout = null
            _ringing.value = false
        }
    }

    companion object {
        const val RING_TIMEOUT_MS = 60_000L
    }
}
