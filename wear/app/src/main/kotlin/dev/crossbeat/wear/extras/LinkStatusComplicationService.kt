package dev.crossbeat.wear.extras

import android.content.Context
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import dev.crossbeat.wear.R
import dev.crossbeat.wear.link.LinkStatusBus
import dev.crossbeat.wear.link.LinkSummary

/** "Conexão com o iPhone": SHORT_TEXT and MONOCHROMATIC_IMAGE, from [LinkStatusBus]. */
class LinkStatusComplicationService : SuspendingComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? =
        build(applicationContext, request.complicationType, LinkStatusBus.summary.value)

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        build(null, type, LinkSummary.CONNECTED)

    /** [context] is null for the preview, which has no tap action. */
    private fun build(context: Context?, type: ComplicationType, summary: LinkSummary): ComplicationData? {
        val (shortText, descriptionText, iconRes) = when (summary) {
            LinkSummary.CONNECTED -> Triple(
                ExtrasText.LINK_CONNECTED,
                ExtrasText.LINK_DESC_CONNECTED,
                R.drawable.ic_stat_crossbeat,
            )
            LinkSummary.CONNECTING -> Triple(
                ExtrasText.LINK_CONNECTING,
                ExtrasText.LINK_DESC_CONNECTING,
                R.drawable.ic_stat_crossbeat,
            )
            LinkSummary.DISCONNECTED -> Triple(
                ExtrasText.LINK_DISCONNECTED,
                ExtrasText.LINK_DESC_DISCONNECTED,
                R.drawable.ic_stat_crossbeat_off,
            )
            LinkSummary.NOT_PAIRED -> Triple(
                ExtrasText.LINK_NOT_PAIRED,
                ExtrasText.LINK_DESC_NOT_PAIRED,
                R.drawable.ic_stat_crossbeat_off,
            )
        }
        val description = plainText(descriptionText)
        // The Crossbeat mark; without its pulse when there is no link.
        val icon = appIcon(this, iconRes)
        val tap = context?.let(::openAppIntent)
        return when (type) {
            ComplicationType.SHORT_TEXT ->
                ShortTextComplicationData.Builder(text = plainText(shortText), contentDescription = description)
                    .setTitle(plainText(ExtrasText.COMPLICATION_IPHONE))
                    .setMonochromaticImage(icon)
                    .setTapAction(tap)
                    .build()
            ComplicationType.MONOCHROMATIC_IMAGE ->
                MonochromaticImageComplicationData.Builder(icon, description)
                    .setTapAction(tap)
                    .build()
            else -> null
        }
    }
}
