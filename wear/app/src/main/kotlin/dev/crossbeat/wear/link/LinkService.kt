package dev.crossbeat.wear.link

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ui.MainActivity
import dev.crossbeat.wear.ui.theme.CrossbeatColors
import dev.crossbeat.wear.ui.formatTime
import kotlinx.coroutines.launch

/**
 * Foreground service of type `connectedDevice` (FR-002) that keeps the process, and so the link,
 * alive while an iPhone is paired. Started by the app, by [BootReceiver] after a reboot or an app
 * update, and after a successful pairing. It stops itself when no iPhone is paired.
 */
class LinkService : LifecycleService() {
    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        if (!goForeground(LinkModule.controller.state.value)) {
            stopSelf()
            return
        }
        LinkModule.controller.start()
        lifecycleScope.launch {
            LinkModule.store.paired.collect { paired ->
                if (paired == null || paired.bondLost) {
                    Log.i(TAG, "link service: no paired iPhone, stopping")
                    stopSelf()
                }
            }
        }
        lifecycleScope.launch {
            LinkModule.controller.state.collect { state ->
                if (state.keepsService) {
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(state))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    private fun goForeground(state: LinkState): Boolean = try {
        startForeground(NOTIFICATION_ID, notification(state), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        true
    } catch (e: SecurityException) {
        // connectedDevice requires BLUETOOTH_CONNECT; the pairing screen asks for it.
        Log.w(TAG, "link service: cannot start in foreground (permission)")
        false
    } catch (e: ForegroundServiceStartNotAllowedException) {
        Log.w(TAG, "link service: foreground start not allowed now")
        false
    }

    private fun notification(state: LinkState): Notification {
        val text = when (state) {
            is LinkState.Connected -> getString(R.string.status_connected)
            is LinkState.Disconnected -> getString(R.string.status_disconnected_since, formatTime(this, state.since))
            is LinkState.Pairing -> getString(R.string.status_pairing)
            else -> getString(R.string.status_connecting)
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_crossbeat)
            .setColor(CrossbeatColors.BlueArgb)
            .setContentTitle(getString(R.string.link_notification_title))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "link_status"
        private const val NOTIFICATION_ID = 1

        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_link_status),
                NotificationManager.IMPORTANCE_MIN,
            ).apply { setShowBadge(false) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        /** Starts the service; safe to call when it is already running. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, LinkService::class.java))
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException: the app is in the background.
                Log.w(TAG, "link service: start not allowed now")
            }
        }
    }
}
