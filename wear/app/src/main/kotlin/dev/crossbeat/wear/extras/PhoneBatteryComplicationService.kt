package dev.crossbeat.wear.extras

import android.content.Context
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import dev.crossbeat.wear.R

/** "Bateria do iPhone": RANGED_VALUE (0..100) and SHORT_TEXT ("87%"), from [PeerStatus]. */
class PhoneBatteryComplicationService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val battery = runCatching { PeerStatus.read(applicationContext) }.getOrNull()
            ?: return NoDataComplicationData()
        return build(applicationContext, request.complicationType, battery)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        build(null, type, PeerBattery(percent = 87, charging = false, updatedAtMs = 0L))

    private fun build(context: Context?, type: ComplicationType, battery: PeerBattery): ComplicationData? {
        val text = plainText("${battery.percent}%")
        val title = plainText(ExtrasText.COMPLICATION_IPHONE)
        val description = plainText(
            buildString {
                append(ExtrasText.COMPLICATION_BATTERY_DESC).append(": ").append(battery.percent).append('%')
                if (battery.charging) append(", ").append(ExtrasText.COMPLICATION_CHARGING)
            },
        )
        // The Crossbeat mark says where the number comes from; a bolt replaces it while charging.
        val icon = appIcon(this, if (battery.charging) R.drawable.ic_stat_charging else R.drawable.ic_stat_crossbeat)
        val tap = context?.let(::openAppIntent)
        return when (type) {
            ComplicationType.RANGED_VALUE ->
                RangedValueComplicationData.Builder(
                    value = battery.percent.toFloat(),
                    min = 0f,
                    max = 100f,
                    contentDescription = description,
                )
                    .setText(text)
                    .setTitle(title)
                    .setMonochromaticImage(icon)
                    .setTapAction(tap)
                    .build()
            ComplicationType.SHORT_TEXT ->
                ShortTextComplicationData.Builder(text = text, contentDescription = description)
                    .setTitle(title)
                    .setMonochromaticImage(icon)
                    .setTapAction(tap)
                    .build()
            else -> null
        }
    }
}
