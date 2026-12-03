package dev.crossbeat.wear.extras

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester

/** Asks the watch face to refresh our complications when their data changes (FR-007). */
internal object ComplicationUpdates {
    private const val TAG = "ComplicationUpdates"

    fun requestPhoneBattery(context: Context) =
        request(context, PhoneBatteryComplicationService::class.java)

    fun requestLinkStatus(context: Context) =
        request(context, LinkStatusComplicationService::class.java)

    private fun request(context: Context, service: Class<*>) {
        try {
            ComplicationDataSourceUpdateRequester
                .create(context, ComponentName(context, service))
                .requestUpdateAll()
        } catch (e: Exception) {
            Log.w(TAG, "Complication update request failed", e)
        }
    }
}

internal fun plainText(text: CharSequence) = PlainComplicationText.Builder(text).build()

/**
 * One of the app's monochrome drawables as a complication image. The Icon carries the package
 * name and the resource id, so the watch face loads it from this app's resources.
 */
internal fun appIcon(context: Context, @DrawableRes resId: Int) =
    MonochromaticImage.Builder(Icon.createWithResource(context, resId)).build()

/** Opens the Crossbeat app when the complication is tapped. */
internal fun openAppIntent(context: Context): PendingIntent? {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
    return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE)
}
