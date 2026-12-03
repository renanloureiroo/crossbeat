package dev.crossbeat.bridge

import android.app.Application
import dev.crossbeat.bridge.samsung.SdkSamsungHealthSource

/**
 * Holds the app's singletons. The hourly sync is scheduled by [MainActivity] (not here), so that
 * a demo launch of a debug build never enqueues work; once enqueued, WorkManager keeps the
 * periodic work across restarts and reboots.
 */
class BridgeApplication : Application() {

    val healthSource: SamsungHealthSource by lazy { SdkSamsungHealthSource(this) }
    val transport: WatchTransport by lazy { DataLayerTransport(this) }
    val stateStore: WatermarkStore by lazy { WatermarkStore(this) }
    val syncEngine: SyncEngine by lazy { SyncEngine(healthSource, WatchSender(transport), stateStore) }
}
