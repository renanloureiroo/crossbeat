package dev.crossbeat.wear.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.crossbeat.wear.AppGraph
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.link.TAG
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Receives the actions of iPhone notifications: the Positive button, the Negative button of
 * calls, and the dismissal (deleteIntent), which sends Negative (FR-007).
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = IphoneNotificationPresenter.ancsActionOf(intent.action) ?: return
        if (!intent.hasExtra(EXTRA_UID)) return
        val uid = intent.getIntExtra(EXTRA_UID, 0)
        val pending = goAsync()
        AppGraph.scope.launch {
            try {
                // Buttons do not cancel the notification by themselves; iOS removes it afterwards too.
                if (intent.action != ACTION_DISMISS) LinkModule.presenter.remove(uid)
                LinkModule.ancs.forgetLocally(uid)
                val sent = withTimeoutOrNull(SEND_TIMEOUT_MS) { LinkModule.ancs.performAction(uid, action) } ?: false
                if (!sent) Log.w(TAG, "notify: action not sent, uid ${uid.toLong() and 0xFFFFFFFFL}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_POSITIVE = "dev.crossbeat.action.ANCS_POSITIVE"
        const val ACTION_NEGATIVE = "dev.crossbeat.action.ANCS_NEGATIVE"
        const val ACTION_DISMISS = "dev.crossbeat.action.ANCS_DISMISS"
        const val EXTRA_UID = "uid"
        private const val SEND_TIMEOUT_MS = 8_000L
    }
}
