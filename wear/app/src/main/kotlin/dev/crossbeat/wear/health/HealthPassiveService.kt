package dev.crossbeat.wear.health

import android.os.SystemClock
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.DataPointContainer

/** Receives passive Health Services data and queues it (spec 003, FR-001). */
class HealthPassiveService : PassiveListenerService() {

    override fun onNewDataPointsReceived(dataPoints: DataPointContainer) {
        try {
            val boot = PassiveMapper.bootInstant(System.currentTimeMillis(), SystemClock.elapsedRealtime())
            val samples = PassiveMapper.fromContainer(dataPoints, boot)
            if (samples.isEmpty()) return
            // Stored synchronously: the service may be stopped as soon as this callback returns.
            val stored = HealthModule.enqueueSamples(this, samples)
            logI("passive health data queued: ${stored.size}")
        } catch (e: Exception) {
            logW("passive health data not queued: ${e.javaClass.simpleName}")
        }
    }

    override fun onPermissionLost() {
        logW("passive health permission lost")
        HealthModule.registerPassive(this, force = true)
    }
}
