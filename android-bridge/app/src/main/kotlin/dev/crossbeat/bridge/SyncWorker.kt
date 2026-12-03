package dev.crossbeat.bridge

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.crossbeat.bridge.demo.DemoMode
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Runs one [SyncEngine] pass. Failures are recorded per kind and retried on the next period. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Work enqueued by an earlier normal run must not read anything while the demo is shown.
        if (DemoMode.active) return Result.success()
        val app = applicationContext as BridgeApplication
        return try {
            app.syncEngine.run()
            Result.success()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure()
        }
    }

    companion object {
        private const val PERIODIC = "crossbeat_health_sync"
        private const val ONE_TIME = "crossbeat_health_sync_now"

        /** Hourly sync; no network constraint (the Data Layer is local Bluetooth/Wi-Fi). */
        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** "Sincronizar agora". */
        fun syncNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>().build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(ONE_TIME, ExistingWorkPolicy.KEEP, request)
        }

        fun oneTimeWorkName(): String = ONE_TIME
    }
}
