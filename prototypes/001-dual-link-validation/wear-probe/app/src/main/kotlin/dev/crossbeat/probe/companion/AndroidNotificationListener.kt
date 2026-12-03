package dev.crossbeat.probe.companion

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.crossbeat.probe.log.EventLog

/**
 * Counts the `CB-AND #NNNN` test notifications mirrored from the Android phone
 * (research.md R11, item 2). Only those titles are written; every other notification
 * is ignored without being read further.
 *
 * Access is granted with:
 * `adb shell cmd notification allow_listener dev.crossbeat.probe/.companion.AndroidNotificationListener`
 */
class AndroidNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val title = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val seq = TEST_TITLE.find(title)?.groupValues?.get(1)?.toIntOrNull() ?: return
        EventLog.write("android_notification", mapOf("testSeq" to seq, "pkg" to sbn.packageName))
    }

    companion object {
        private val TEST_TITLE = Regex("""^CB-AND #(\d+)""")
    }
}
