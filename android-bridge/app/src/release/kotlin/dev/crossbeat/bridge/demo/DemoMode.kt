package dev.crossbeat.bridge.demo

import android.content.Intent
import dev.crossbeat.bridge.ui.BridgeUiState

/**
 * Release twin of the debug demo mode (spec 006, FR-004): the demo does not exist in release
 * builds, whatever the launch intent says.
 */
@Suppress("UNUSED_PARAMETER")
object DemoMode {
    const val active: Boolean = false

    fun stateFor(intent: Intent?): BridgeUiState? = null
}
