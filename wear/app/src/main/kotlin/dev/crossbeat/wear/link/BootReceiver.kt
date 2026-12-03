package dev.crossbeat.wear.link

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.crossbeat.wear.AppGraph
import kotlinx.coroutines.launch

/** Starts [LinkService] after a reboot or an app update when an iPhone is paired (FR-002). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        AppGraph.scope.launch {
            try {
                val paired = LinkModule.store.current()
                Log.i(TAG, "boot receiver: ${intent.action}, paired ${paired != null}")
                if (paired != null && !paired.bondLost) LinkService.start(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
