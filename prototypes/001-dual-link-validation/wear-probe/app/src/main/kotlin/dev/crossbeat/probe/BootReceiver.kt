package dev.crossbeat.probe

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Starts the service after a reboot (FR-009, FR-012). The service writes `boot`, resumes
 * the open session in the same file ([dev.crossbeat.probe.log.Session] is persisted) and
 * resumes the link once Bluetooth is on.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        LinkService.send(context, LinkService.ACTION_START) {
            putExtra(LinkService.EXTRA_CAUSE, "boot")
        }
    }
}
