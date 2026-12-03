package dev.crossbeat.probe

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Exact allow-while-idle alarm for the 60-second heartbeat. While the service is alive it
 * only writes the heartbeat; if the process died, the alarm restarts the service (an exact
 * alarm may start a foreground service), which writes `service_start` with cause `restart`.
 */
class HeartbeatReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val service = LinkService.instance
        if (service != null) {
            service.onHeartbeatAlarm()
        } else {
            LinkService.send(context, LinkService.ACTION_HEARTBEAT)
        }
    }
}
