package dev.crossbeat.notifier

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Test notifications `CB-AND #NNNN` for the Android side of the validation (research.md R11,
 * hardware result of 2026-11-27). Throwaway: not the android-bridge, not product code (FR-023).
 *
 * Each notification uses id = NNNN and tag `cbandNNNN`. The watch's `WNotiLogReader` finds
 * the id in the mirrored notification key, so the id is the sequence number.
 * A series always starts at #0001: notification k fires at `first + (k - 1) * interval`.
 * Test notifications use #9001 and up, outside any series.
 */
object Notifier {
    const val CHANNEL = "cb-and"
    const val EXTRA_SEQ = "seq"
    private const val PREFS = "notifier"
    private const val TEST_BASE = 9000

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Notificações de teste", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    /** Schedules `count` notifications, `intervalMinutes` apart; the first fires in 1 minute. Returns the first time. */
    fun scheduleSeries(context: Context, count: Int, intervalMinutes: Int): Long {
        cancelSeries(context)
        val first = System.currentTimeMillis() + 60_000L
        for (k in 1..count) {
            schedule(context, k, first + (k - 1) * intervalMinutes * 60_000L)
        }
        prefs(context).edit()
            .putInt("count", count)
            .putInt("sent", 0)
            .putLong("first", first)
            .putInt("interval", intervalMinutes)
            .putString("log", "")
            .apply()
        return first
    }

    fun cancelSeries(context: Context) {
        val count = prefs(context).getInt("count", 0)
        val alarms = context.getSystemService(AlarmManager::class.java)
        for (k in 1..count) alarms.cancel(pending(context, k))
        prefs(context).edit().putInt("count", 0).apply()
    }

    /** Three test notifications 20 s apart, numbered #9001 and up (task T058). */
    fun scheduleTest(context: Context) {
        val base = prefs(context).getInt("nextTest", TEST_BASE + 1)
        val now = System.currentTimeMillis()
        for (i in 0 until 3) schedule(context, base + i, now + 5_000L + i * 20_000L)
        prefs(context).edit().putInt("nextTest", base + 3).apply()
    }

    private fun schedule(context: Context, seq: Int, at: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context, seq)
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun pending(context: Context, seq: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        seq,
        Intent(context, PostReceiver::class.java).putExtra(EXTRA_SEQ, seq),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Posts `CB-AND #NNNN` and records the real post time. */
    fun post(context: Context, seq: Int) {
        ensureChannel(context)
        val title = "CB-AND #%04d".format(Locale.ROOT, seq)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText("Crossbeat test notification")
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify("cband%04d".format(Locale.ROOT, seq), seq, notification)
        val p = prefs(context)
        val line = "${iso(System.currentTimeMillis())} sent $title"
        val edit = p.edit().putString("log", (p.getString("log", "") + "\n" + line).trim())
        if (seq < TEST_BASE) edit.putInt("sent", p.getInt("sent", 0) + 1)
        edit.apply()
    }

    data class Status(val count: Int, val sent: Int, val first: Long, val interval: Int, val log: String)

    fun status(context: Context): Status {
        val p = prefs(context)
        return Status(p.getInt("count", 0), p.getInt("sent", 0), p.getLong("first", 0), p.getInt("interval", 0), p.getString("log", "") ?: "")
    }

    fun iso(ms: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT).format(Date(ms))
}
