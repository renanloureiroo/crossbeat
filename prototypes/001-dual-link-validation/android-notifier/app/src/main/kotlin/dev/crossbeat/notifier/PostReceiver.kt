package dev.crossbeat.notifier

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fired by the exact alarm of each test notification. */
class PostReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val seq = intent.getIntExtra(Notifier.EXTRA_SEQ, -1)
        if (seq > 0) Notifier.post(context, seq)
    }
}
