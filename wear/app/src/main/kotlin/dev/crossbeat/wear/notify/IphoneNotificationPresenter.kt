package dev.crossbeat.wear.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ancs.AncsAction
import dev.crossbeat.wear.ancs.AncsCategory
import dev.crossbeat.wear.ancs.IphoneNotification
import dev.crossbeat.wear.call.IncomingCallActivity
import dev.crossbeat.wear.link.TAG
import dev.crossbeat.wear.ui.theme.CrossbeatColors

/**
 * Shows iPhone notifications as Wear OS notifications (FR-006 to FR-008).
 *
 * - Channel `iphone` (high importance, vibrates) for new notifications; `iphone_silent` (low) for
 *   Silent and PreExisting ones, so a reconnection does not vibrate again.
 * - The Android notification id is the ANCS UID.
 * - Dismissing sends the Negative action; the Positive action is a button when iOS gives a label.
 * - IncomingCall uses the system `CallStyle` (Answer = Positive, Decline = Negative) and opens
 *   [IncomingCallActivity] through a full-screen intent; the screen vibrates like a ringing
 *   phone while it is shown.
 * - Messages of conversation apps (ANCS category Social) use `MessagingStyle`, with the sender
 *   and the text; the other categories keep title and expandable text (spec 006, FR-010).
 *
 * Content goes only to the NotificationManager; nothing is written to disk.
 */
class IphoneNotificationPresenter(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    init {
        createChannels()
    }

    private fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        val alerting = NotificationChannel(CHANNEL_ALERT, context.getString(R.string.channel_iphone), NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 150, 250)
        }
        val silent = NotificationChannel(CHANNEL_SILENT, context.getString(R.string.channel_iphone_silent), NotificationManager.IMPORTANCE_LOW).apply {
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannels(listOf(alerting, silent))
    }

    /** Posts or replaces the notification [n]. [update] = Modified event (never alerts again). */
    @SuppressLint("MissingPermission")
    fun show(n: IphoneNotification, update: Boolean) {
        if (!canPost()) {
            Log.w(TAG, "notify: not allowed to post")
            return
        }
        val alert = n.alerts && !update
        val notification = when (notificationKindOf(n)) {
            NotificationKind.Call -> callNotification(n, alert)
            NotificationKind.Conversation -> regularNotification(n, alert).setStyle(conversationStyle(n))
            NotificationKind.Regular -> regularNotification(n, alert)
        }
        manager.notify(TAG_IPHONE, n.uid, notification.build())
    }

    fun remove(uid: Int) {
        manager.cancel(TAG_IPHONE, uid)
    }

    /** Cancels every iPhone notification (and only those: extras and health post their own). */
    fun cancelAll() {
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.notification.channelId == CHANNEL_ALERT || it.notification.channelId == CHANNEL_SILENT }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    private fun canPost(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            manager.areNotificationsEnabled()

    private fun regularNotification(n: IphoneNotification, alert: Boolean): NotificationCompat.Builder {
        val title = n.title.ifBlank { n.appName }
        val body = messageBodyOf(n)
        val b = NotificationCompat.Builder(context, if (alert) CHANNEL_ALERT else CHANNEL_SILENT)
            .setSmallIcon(R.drawable.ic_stat_crossbeat)
            .setColor(CrossbeatColors.BlueArgb)
            .setContentTitle(title)
            .setContentText(body)
            .setSubText(n.appName)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOnlyAlertOnce(!alert)
            .setSilent(!alert)
            .setAutoCancel(true)
            .setCategory(categoryOf(n))
            .setDeleteIntent(actionIntent(NotificationActionReceiver.ACTION_DISMISS, n.uid))
        n.positiveLabel?.let { label ->
            b.addAction(NotificationCompat.Action.Builder(0, label, actionIntent(NotificationActionReceiver.ACTION_POSITIVE, n.uid)).build())
        }
        return b
    }

    /**
     * One message from the sender named by the ANCS title. The "user" person is required by the
     * style and only names replies, which the watch never adds. No shortcut is published: that
     * would write the conversation to disk.
     */
    private fun conversationStyle(n: IphoneNotification): NotificationCompat.MessagingStyle {
        val user = Person.Builder().setName(context.getString(R.string.notification_user)).build()
        val sender = Person.Builder().setName(n.title).build()
        return NotificationCompat.MessagingStyle(user)
            .setGroupConversation(false)
            .addMessage(messageBodyOf(n), System.currentTimeMillis(), sender)
    }

    private fun callNotification(n: IphoneNotification, alert: Boolean): NotificationCompat.Builder {
        val caller = n.title.ifBlank { n.subtitle }.ifBlank { context.getString(R.string.call_unknown_caller) }
        val screen = PendingIntent.getActivity(
            context,
            0,
            IncomingCallActivity.intent(context, n.uid).setData(uri(n.uid, "call")),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val style = NotificationCompat.CallStyle.forIncomingCall(
            Person.Builder().setName(caller).setImportant(true).build(),
            actionIntent(NotificationActionReceiver.ACTION_NEGATIVE, n.uid),
            actionIntent(NotificationActionReceiver.ACTION_POSITIVE, n.uid),
        )
        return NotificationCompat.Builder(context, if (alert) CHANNEL_ALERT else CHANNEL_SILENT)
            .setSmallIcon(R.drawable.ic_stat_crossbeat)
            .setColor(CrossbeatColors.BlueArgb)
            .setContentTitle(caller)
            .setContentText(context.getString(R.string.call_incoming))
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setOnlyAlertOnce(!alert)
            .setContentIntent(screen)
            // The system refuses a CallStyle notification without a full-screen intent (or a
            // foreground service), so it is always set. The call screen still opens only for a
            // new call: the silent channel has low importance, which never launches it.
            .setFullScreenIntent(screen, alert)
    }

    private fun actionIntent(action: String, uid: Int): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .setData(uri(uid, action))
            .putExtra(NotificationActionReceiver.EXTRA_UID, uid)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Unique data per UID and action, so PendingIntents of different notifications do not collide. */
    private fun uri(uid: Int, what: String): Uri =
        "crossbeat://ancs/${uid.toLong() and 0xFFFFFFFFL}/$what".toUri()

    private fun categoryOf(n: IphoneNotification): String = when (n.category) {
        AncsCategory.Email -> NotificationCompat.CATEGORY_EMAIL
        AncsCategory.Social -> NotificationCompat.CATEGORY_MESSAGE
        AncsCategory.MissedCall, AncsCategory.Voicemail -> NotificationCompat.CATEGORY_MISSED_CALL
        AncsCategory.Schedule -> NotificationCompat.CATEGORY_EVENT
        else -> NotificationCompat.CATEGORY_STATUS
    }

    companion object {
        const val CHANNEL_ALERT = "iphone"
        /** Tag of every iPhone notification: ANCS UIDs start at 0 and would collide with other untagged ids. */
        const val TAG_IPHONE = "iphone"
        const val CHANNEL_SILENT = "iphone_silent"

        /** Maps the receiver actions to ANCS actions. */
        fun ancsActionOf(action: String?): AncsAction? = when (action) {
            NotificationActionReceiver.ACTION_POSITIVE -> AncsAction.Positive
            NotificationActionReceiver.ACTION_NEGATIVE, NotificationActionReceiver.ACTION_DISMISS -> AncsAction.Negative
            else -> null
        }
    }
}
