package dev.crossbeat.bridge

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.crossbeat.bridge.demo.DemoMode
import dev.crossbeat.bridge.ui.BridgeScreen
import dev.crossbeat.bridge.ui.BridgeUiState
import dev.crossbeat.bridge.ui.BridgeViewModel
import dev.crossbeat.bridge.ui.theme.CrossbeatTheme

class MainActivity : ComponentActivity() {

    // Lazy: never created in demo mode, so the demo does not reach the SDK, WorkManager or the
    // Data Layer through it.
    private val viewModel: BridgeViewModel by viewModels()

    /** Sample state for screenshots; always null in release builds (see [DemoMode]). */
    private var demoState: BridgeUiState? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dark only: transparent bars with light icons, whatever the system theme is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        demoState = DemoMode.stateFor(intent)
        if (demoState == null) SyncWorker.schedulePeriodic(this)

        setContent {
            CrossbeatTheme {
                val demo = demoState
                if (demo != null) {
                    BridgeScreen(state = demo, onGrantPermissions = {}, onCheckWatch = {}, onSyncNow = {})
                } else {
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    BridgeScreen(
                        state = state,
                        onGrantPermissions = { viewModel.requestPermissions(this) },
                        onCheckWatch = viewModel::refresh,
                        onSyncNow = viewModel::syncNow,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Permissions may have changed in Samsung Health while we were in the background.
        if (demoState == null) viewModel.refresh()
    }
}
