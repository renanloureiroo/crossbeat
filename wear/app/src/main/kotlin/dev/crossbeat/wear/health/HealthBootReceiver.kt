package dev.crossbeat.wear.health

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Registers the passive listener again after a reboot. Health Services usually keeps the
 * registration, but registering again is cheap and covers the cases where it does not.
 */
class HealthBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        try {
            HealthModule.registerPassive(context, force = true)
                .invokeOnCompletion { pending.finish() }
        } catch (e: Exception) {
            logW("health boot registration failed: ${e.javaClass.simpleName}")
            pending.finish()
        }
    }
}
