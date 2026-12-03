package dev.crossbeat.bridge.demo

import android.content.Intent
import dev.crossbeat.bridge.KindState
import dev.crossbeat.bridge.LastRun
import dev.crossbeat.bridge.SdkStatus
import dev.crossbeat.bridge.SyncStatus
import dev.crossbeat.bridge.model.HealthKind
import dev.crossbeat.bridge.ui.BridgeUiState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Demo mode for store screenshots (spec 006, FR-004). Debug builds only: `src/release` has a
 * twin that never activates.
 *
 *     adb shell am start -n com.renanloureiroo.crossbeat/dev.crossbeat.bridge.MainActivity --ez demo true
 *
 * It shows sample data built here. Nothing is read from the Samsung Health Data SDK, nothing is
 * enqueued in WorkManager and the Data Layer is not used; a sync worker that was already
 * scheduled returns without doing anything while the demo is active.
 */
object DemoMode {
    private const val EXTRA = "demo"

    /** True from the first demo launch until the process ends. */
    @Volatile
    var active: Boolean = false
        private set

    /** The sample state when [intent] asks for the demo, null otherwise. */
    fun stateFor(intent: Intent?): BridgeUiState? {
        if (intent?.getBooleanExtra(EXTRA, false) != true) return null
        active = true
        return sampleState()
    }

    private fun sampleState(): BridgeUiState {
        val zone = ZoneId.systemDefault()
        // One hourly pass, earlier today: every kind was read in the same run.
        val lastRun = LocalDate.now(zone).atTime(LocalTime.of(9, 40)).atZone(zone).toInstant()
        fun at(hour: Int, minute: Int): Instant =
            LocalDate.now(zone).atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant()

        fun run(status: SyncStatus, items: Int) = LastRun(lastRun, status, readCount = items, ackedCount = items)
        return BridgeUiState(
            sdkBundled = true,
            sdkStatus = SdkStatus.AVAILABLE,
            granted = HealthKind.entries.toSet(),
            watchReachable = true,
            kinds = mapOf(
                HealthKind.SLEEP to KindState(at(6, 30), run(SyncStatus.OK, 38)),
                HealthKind.SPO2 to KindState(at(6, 28), run(SyncStatus.OK, 12)),
                HealthKind.WORKOUT to KindState(at(7, 45), run(SyncStatus.NOTHING_NEW, 0)),
                HealthKind.ACTIVE_CALORIES to KindState(at(9, 0), run(SyncStatus.OK, 3)),
            ),
            syncing = false,
        )
    }
}
