package dev.crossbeat.wear.demo

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable

/**
 * Release twin of the debug demo mode (spec 006, FR-004): there is no demo in release builds.
 * The real one lives in `src/debug`.
 */
object DemoHooks {
    @Suppress("UNUSED_PARAMETER")
    fun content(activity: ComponentActivity, intent: Intent): (@Composable () -> Unit)? = null
}
