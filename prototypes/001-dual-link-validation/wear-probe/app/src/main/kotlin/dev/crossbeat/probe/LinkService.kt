package dev.crossbeat.probe

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.HandlerThread
import android.os.Handler
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import dev.crossbeat.probe.companion.CompanionLinkMonitor
import dev.crossbeat.probe.link.LinkController
import dev.crossbeat.probe.log.EventLog
import dev.crossbeat.probe.log.Session
import dev.crossbeat.probe.log.SessionConfig

/**
 * Foreground service of type `connectedDevice` (research.md R8). It owns the link with
 * the iPhone, the Android-side monitor and the heartbeat. The screen talks to it only
 * through intents, so the link keeps running with the screen off (FR-008).
 *
 * The heartbeat uses exact allow-while-idle alarms instead of a Handler, so it still fires
 * while the watch dozes; 60 per hour is under the system quota of 72.
 */
class LinkService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var link: LinkController
    private lateinit var companion: CompanionLinkMonitor
    private var announced = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("link").apply { start() }
        handler = Handler(thread.looper)
        link = LinkController(applicationContext, handler)
        companion = CompanionLinkMonitor(applicationContext) { link.companionAddress }
        handler.post {
            link.register()
            companion.register()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start may come from startForegroundService (boot, alarm with the service dead),
        // which requires startForeground. While running, [send] uses startService instead, so
        // the fixed notification is posted once and not republished every minute.
        startInForeground()
        val action = intent?.action
        if (!announced) {
            announced = true
            instance = this
            val cause = when {
                intent == null || action == ACTION_HEARTBEAT -> "restart"
                else -> intent.getStringExtra(EXTRA_CAUSE) ?: "ui"
            }
            handler.post {
                // `boot` only after a real reboot: Android 15+ also delivers BOOT_COMPLETED to an
                // app leaving the force-stopped state, which must not look like a reboot.
                val prefs = getSharedPreferences("service", MODE_PRIVATE)
                val realBoot = EventLog.bootCount >= 0 && prefs.getInt("lastBoot", -1) != EventLog.bootCount
                prefs.edit().putInt("lastBoot", EventLog.bootCount).apply()
                if (realBoot && cause == "boot") EventLog.write("boot")
                EventLog.write("service_start", mapOf("cause" to if (cause == "boot" && !realBoot) "restart" else cause))
                // Resumes an open link after boot or restart; waits for Bluetooth if it is off.
                link.resumeIfEnabled()
            }
            scheduleHeartbeat()
        }
        if (intent != null) handler.post { handle(intent) }
        return START_STICKY
    }

    /** Called by [HeartbeatReceiver] while the service is alive. */
    fun onHeartbeatAlarm() {
        handler.post {
            heartbeat()
            scheduleHeartbeat()
        }
    }

    private fun handle(intent: Intent) {
        when (intent.action) {
            ACTION_HEARTBEAT -> {
                heartbeat()
                scheduleHeartbeat()
            }
            ACTION_LINK_START -> link.start(
                intent.getStringExtra(EXTRA_TOPOLOGY) ?: "B",
                intent.getStringExtra(EXTRA_STRATEGY) ?: "b-autoconnect",
            )
            ACTION_LINK_STOP -> link.stop()
            ACTION_SESSION_START -> {
                val config = SessionConfig(
                    sessionId = SessionConfig.newId(intent.getStringExtra(EXTRA_TOPOLOGY)!!),
                    kind = intent.getStringExtra(EXTRA_KIND)!!,
                    topology = intent.getStringExtra(EXTRA_TOPOLOGY)!!,
                    strategy = intent.getStringExtra(EXTRA_STRATEGY)!!,
                    iosAppRole = intent.getStringExtra(EXTRA_IOS_ROLE)!!,
                    iosAppState = intent.getStringExtra(EXTRA_IOS_STATE)!!,
                    startedAt = System.currentTimeMillis(),
                )
                if (Session.start(applicationContext, config) && config.topology != "none") {
                    link.start(config.topology, config.strategy)
                }
            }
            ACTION_SESSION_END -> {
                Session.end(applicationContext)
                link.stop()
            }
            ACTION_MARKER -> EventLog.write(
                "marker",
                mapOf(
                    "label" to intent.getStringExtra(EXTRA_LABEL),
                    "kind" to intent.getStringExtra(EXTRA_KIND),
                    "trial" to intent.getIntExtra(EXTRA_TRIAL, 0).takeIf { it > 0 },
                    "phase" to intent.getStringExtra(EXTRA_PHASE),
                ),
            )
            ACTION_SET_COMPANION -> link.companionAddress = intent.getStringExtra(EXTRA_ADDRESS)
        }
    }

    private fun heartbeat() {
        val battery = getSystemService(BatteryManager::class.java)
        val power = getSystemService(PowerManager::class.java)
        EventLog.write(
            "heartbeat",
            mapOf(
                "linkState" to link.snapshot.value.state.wire,
                "battery" to battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
                "charging" to battery.isCharging,
                "powerSave" to power.isPowerSaveMode,
            ),
        )
    }

    private fun scheduleHeartbeat() {
        val alarms = getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            this,
            0,
            Intent(this, HeartbeatReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val at = SystemClock.elapsedRealtime() + HEARTBEAT_MS
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending)
        }
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Link do protótipo", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("CB Probe")
            .setContentText("Registrando o link")
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
    }

    override fun onDestroy() {
        instance = null
        handler.post {
            link.unregister()
            companion.unregister()
        }
        thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "dev.crossbeat.probe.START"
        const val ACTION_HEARTBEAT = "dev.crossbeat.probe.HEARTBEAT"
        const val ACTION_LINK_START = "dev.crossbeat.probe.LINK_START"
        const val ACTION_LINK_STOP = "dev.crossbeat.probe.LINK_STOP"
        const val ACTION_SESSION_START = "dev.crossbeat.probe.SESSION_START"
        const val ACTION_SESSION_END = "dev.crossbeat.probe.SESSION_END"
        const val ACTION_MARKER = "dev.crossbeat.probe.MARKER"
        const val ACTION_SET_COMPANION = "dev.crossbeat.probe.SET_COMPANION"

        const val EXTRA_CAUSE = "cause"
        const val EXTRA_TOPOLOGY = "topology"
        const val EXTRA_STRATEGY = "strategy"
        const val EXTRA_KIND = "kind"
        const val EXTRA_IOS_ROLE = "iosAppRole"
        const val EXTRA_IOS_STATE = "iosAppState"
        const val EXTRA_LABEL = "label"
        const val EXTRA_TRIAL = "trial"
        const val EXTRA_PHASE = "phase"
        const val EXTRA_ADDRESS = "address"

        private const val CHANNEL = "link"
        private const val NOTIFICATION_ID = 1
        private const val HEARTBEAT_MS = 60_000L

        /** The running service, if any (same process). */
        @Volatile var instance: LinkService? = null

        fun send(context: Context, action: String, extras: Intent.() -> Unit = {}) {
            val intent = Intent(context, LinkService::class.java).setAction(action).apply(extras)
            if (instance != null) context.startService(intent) else context.startForegroundService(intent)
        }
    }
}
