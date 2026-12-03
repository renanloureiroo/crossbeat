package dev.crossbeat.wear.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri

/** Runtime permissions of the iPhone link, asked on demand with an explanation (constitution). */
object Permissions {
    val LINK: Array<String> = arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.POST_NOTIFICATIONS,
    )

    fun missing(context: Context): List<String> =
        LINK.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }

    /** Android 14+ restricts full-screen intents (incoming call screen); the user may allow it in settings. */
    fun canUseFullScreenIntent(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /**
     * Opens the settings screen where the user can allow the call screen. Wear OS (Samsung included) has no
     * "full-screen intents" screen, so starting it throws; fall back to the app's notification settings and
     * then to the app details. Returns false when no settings screen could be opened.
     */
    fun openCallScreenSettings(context: Context): Boolean {
        val pkg = context.packageName
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, "package:$pkg".toUri()))
            }
            add(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
            add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$pkg".toUri()))
        }
        return firstLaunched(candidates) { context.startActivity(it) } != null
    }

    /** Tries each candidate in order and returns the first one [launch] accepted without throwing. */
    internal fun <T> firstLaunched(candidates: List<T>, launch: (T) -> Unit): T? =
        candidates.firstOrNull { runCatching { launch(it) }.isSuccess }
}
