package dev.crossbeat.bridge.ui

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.crossbeat.bridge.BridgeApplication
import dev.crossbeat.bridge.BuildConfig
import dev.crossbeat.bridge.KindState
import dev.crossbeat.bridge.SdkStatus
import dev.crossbeat.bridge.SyncWorker
import dev.crossbeat.bridge.model.HealthKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BridgeUiState(
    val sdkBundled: Boolean = BuildConfig.HAS_SAMSUNG_SDK,
    /** Null while checking. */
    val sdkStatus: SdkStatus? = null,
    val granted: Set<HealthKind> = emptySet(),
    /** Null while checking. */
    val watchReachable: Boolean? = null,
    val kinds: Map<HealthKind, KindState> = emptyMap(),
    val syncing: Boolean = false,
)

private data class Probe(
    val sdkStatus: SdkStatus? = null,
    val granted: Set<HealthKind> = emptySet(),
    val watchReachable: Boolean? = null,
)

class BridgeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as BridgeApplication
    private val probe = MutableStateFlow(Probe())

    private val syncing = WorkManager.getInstance(application)
        .getWorkInfosForUniqueWorkFlow(SyncWorker.oneTimeWorkName())
        .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED } }

    val state: StateFlow<BridgeUiState> =
        combine(probe, app.stateStore.states, syncing) { p, kinds, isSyncing ->
            BridgeUiState(
                sdkStatus = p.sdkStatus,
                granted = p.granted,
                watchReachable = p.watchReachable,
                kinds = kinds,
                syncing = isSyncing,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BridgeUiState())

    private var wasSyncing = false

    init {
        // Refresh the watch and permission state when an on-demand sync finishes.
        viewModelScope.launch {
            syncing.collect { now ->
                if (wasSyncing && !now) refresh()
                wasSyncing = now
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val status = app.healthSource.status()
            val granted = if (status == SdkStatus.AVAILABLE) app.healthSource.grantedKinds() else emptySet()
            probe.update { it.copy(sdkStatus = status, granted = granted) }
        }
        viewModelScope.launch {
            probe.update { it.copy(watchReachable = null) }
            val reachable = app.transport.reachableWatch() != null
            probe.update { it.copy(watchReachable = reachable) }
        }
    }

    fun requestPermissions(activity: Activity) {
        viewModelScope.launch {
            val granted = app.healthSource.requestPermissions(activity)
            probe.update { it.copy(granted = granted) }
            refresh()
        }
    }

    fun syncNow() {
        SyncWorker.syncNow(getApplication())
    }
}
