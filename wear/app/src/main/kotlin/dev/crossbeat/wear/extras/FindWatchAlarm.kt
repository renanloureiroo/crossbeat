package dev.crossbeat.wear.extras

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ui.theme.CrossbeatColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * "Buscar relógio": vibrates and plays the default alarm sound for up to 60 s (FR-001), and shows
 * [FindWatchActivity]. Background activity starts are restricted, so the activity is opened by a
 * full-screen-intent notification on the [CHANNEL_ID] channel. The sound and vibration belong to
 * the process (kept alive by the link foreground service), not to the activity, so they work even
 * if the system shows the notification as a heads-up instead of the full screen.
 *
 * Call from the main thread.
 */
object FindWatchAlarm {
    const val CHANNEL_ID = "find"
    const val MAX_RING_MS = 60_000L
    private const val NOTIFICATION_ID = 0x5F1D
    private const val TAG = "FindWatchAlarm"
    private val VIBRATION_PATTERN = longArrayOf(0, 700, 300, 700, 900)

    private val _ringing = MutableStateFlow(false)
    val ringing: StateFlow<Boolean> = _ringing

    private val mainScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + dev.crossbeat.wear.diag.ErrorLog.coroutineHandler)
    private var appContext: Context? = null
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var timeout: Job? = null

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            ExtrasText.FIND_WATCH_CHANNEL,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            // Sound and vibration are played by the alarm itself, for as long as it rings.
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    fun start(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!_ringing.value) {
            _ringing.value = true
            acquireWakeLock(app)
            startVibration(app)
            startSound(app)
        }
        timeout?.cancel()
        timeout = mainScope.launch {
            delay(MAX_RING_MS)
            stop()
        }
        showUi(app)
    }

    fun stop() {
        timeout?.cancel()
        timeout = null
        if (!_ringing.value) return
        _ringing.value = false
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        wakeLock?.let { if (it.isHeld) runCatching { it.release() } }
        wakeLock = null
        appContext?.let { NotificationManagerCompat.from(it).cancel(NOTIFICATION_ID) }
    }

    private fun acquireWakeLock(context: Context) {
        val power = context.getSystemService(PowerManager::class.java) ?: return
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "crossbeat:find-watch").apply {
            setReferenceCounted(false)
            acquire(MAX_RING_MS + 5_000L)
        }
    }

    private fun startVibration(context: Context) {
        val v = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        if (!v.hasVibrator()) return
        vibrator = v
        v.vibrate(
            VibrationEffect.createWaveform(VIBRATION_PATTERN, 0),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
    }

    private fun startSound(context: Context) {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return
        try {
            ringtone = RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                isLooping = true
                play()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not play the alarm sound", e)
        }
    }

    @SuppressLint("MissingPermission") // checked through areNotificationsEnabled()
    private fun showUi(context: Context) {
        val intent = Intent(context, FindWatchActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notifications = NotificationManagerCompat.from(context)
        if (notifications.areNotificationsEnabled()) {
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_crossbeat)
                .setColor(CrossbeatColors.OrangeArgb)
                .setContentTitle(ExtrasText.FIND_WATCH_TITLE)
                .setContentText(ExtrasText.FIND_WATCH_BODY)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pending)
                .setFullScreenIntent(pending, true)
                .setTimeoutAfter(MAX_RING_MS)
                .build()
            try {
                notifications.notify(NOTIFICATION_ID, notification)
            } catch (e: SecurityException) {
                Log.w(TAG, "Notification permission revoked", e)
            }
        }
        // Works when the app is in the foreground; silently blocked otherwise.
        runCatching { context.startActivity(intent) }
    }
}
