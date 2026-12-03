package dev.crossbeat.wear.demo

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import dev.crossbeat.protocol.v1.CameraState
import dev.crossbeat.protocol.v1.DeviceStatus
import dev.crossbeat.wear.AppGraph
import dev.crossbeat.wear.ams.MediaState
import dev.crossbeat.wear.ams.PlaybackState
import dev.crossbeat.wear.ams.RemoteCommand
import dev.crossbeat.wear.ancs.AncsCategory
import dev.crossbeat.wear.ancs.AncsStatus
import dev.crossbeat.wear.ancs.IphoneNotification
import dev.crossbeat.wear.call.CallContent
import dev.crossbeat.wear.extras.CameraActions
import dev.crossbeat.wear.extras.CameraContent
import dev.crossbeat.wear.extras.CameraMode
import dev.crossbeat.wear.extras.CameraUi
import dev.crossbeat.wear.extras.FeatureAvailability
import dev.crossbeat.wear.extras.FindPhoneTileService
import dev.crossbeat.wear.extras.FindPhoneTileState
import dev.crossbeat.wear.extras.PeerStatus
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.link.LinkState
import dev.crossbeat.wear.link.LinkStatusBus
import dev.crossbeat.wear.link.LinkSummary
import dev.crossbeat.wear.media.MediaContent
import dev.crossbeat.wear.ui.HomeContent
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Demo mode (spec 006, FR-004), debug builds only: the real screens with sample data, used for
 * the store screenshots. The release source set has a twin of this object that does nothing, so
 * no demo code ships.
 *
 * ```
 * adb shell am start -S -n com.renanloureiroo.crossbeat/dev.crossbeat.wear.ui.MainActivity --es demo home
 * ```
 *
 * States: `home`, `media`, `call`, `camera` (the "Câmera do Crossbeat" mode over a sample
 * preview drawn here), `camera_native` (the "Câmera do iPhone" mode), `notification` (posts a
 * sample conversation notification over the home screen; needs the notification permission) and
 * `watchface` (gives the two complications sample values: "Conectado" and an 87% iPhone battery).
 *
 * The system surfaces (spec 006, US5) have their own states, all over the home screen:
 * `media_system` publishes the sample track on the system media session, with its media
 * notification; `call_notification` posts the sample incoming call (the call screen it opens
 * closes at once, because no such call exists); `find_tile` and `find_tile_ringing` fix the
 * state of the "Buscar iPhone" tile until the app is stopped.
 *
 * `MainActivity` returns before it starts the link when a demo is shown: no Bluetooth, no
 * foreground service, no health permission request. Buttons do nothing.
 */
object DemoHooks {
    private const val EXTRA_DEMO = "demo"
    private const val SAMPLE_NOTIFICATION_UID = 0x00C0FFEE
    private const val SAMPLE_CALL_UID = 0x00C0FFEF

    /** The demo screen asked by [intent], or null to run the real app. */
    fun content(activity: ComponentActivity, intent: Intent): (@Composable () -> Unit)? =
        when (intent.getStringExtra(EXTRA_DEMO)) {
            "home" -> { { Home() } }
            "media" -> { { MediaContent(state = sampleMedia, send = {}) } }
            "call" -> { { CallContent(caller = "Mãe", onAnswer = {}, onDecline = {}) } }
            "camera" -> { { CrossbeatCamera() } }
            "camera_native" -> { { IphoneCamera() } }
            "watchface" -> {
                // Sample values for the two complications of the Crossbeat watch face. The
                // battery is saved like a real one and lasts until the iPhone sends another.
                LinkStatusBus.publish(LinkSummary.CONNECTED)
                AppGraph.scope.launch { PeerStatus.update(DeviceStatus(battery_percent = 87, charging = false)) }
                return { Home() }
            }
            "notification" -> {
                LinkModule.presenter.show(sampleNotification, update = false)
                return { Home() }
            }
            "call_notification" -> {
                LinkModule.presenter.show(sampleCall, update = false)
                return { Home() }
            }
            "media_system" -> {
                LinkModule.mediaSession.render(sampleMedia)
                return { Home() }
            }
            "find_tile", "find_tile_ringing" -> {
                FindPhoneTileService.stateOverride =
                    if (intent.getStringExtra(EXTRA_DEMO) == "find_tile") FindPhoneTileState.Idle else FindPhoneTileState.Ringing
                FindPhoneTileService.requestUpdate(activity)
                return { Home() }
            }
            else -> null
        }

    @Composable
    private fun Home() {
        HomeContent(
            link = LinkState.Connected(since = todayAt(hour = 8, minute = 12)),
            ancs = AncsStatus.Authorized,
            iphoneName = "iPhone",
            permissionsMissing = false,
            fullScreenAllowed = true,
            onNavigate = {},
            onAllowCallScreen = {},
        )
    }

    @Composable
    private fun CrossbeatCamera() {
        val preview = remember { samplePreview().asImageBitmap() }
        CameraContent(
            ui = CameraUi(mode = CameraMode.CROSSBEAT),
            iphoneReady = true,
            availability = FeatureAvailability.AVAILABLE,
            camera = CameraState(ready = true, front = false),
            preview = preview,
            actions = CameraActions(),
        )
    }

    @Composable
    private fun IphoneCamera() {
        CameraContent(
            ui = CameraUi(mode = CameraMode.IPHONE),
            iphoneReady = true,
            availability = FeatureAvailability.AVAILABLE,
            camera = null,
            preview = null,
            actions = CameraActions(),
        )
    }

    /**
     * A 240 px square "viewfinder" drawn here (the size of a real preview frame), so the demo
     * needs no image file: evening sky, sun, two ridges and a lake.
     */
    private fun samplePreview(): Bitmap {
        val size = 240
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun color(rgb: Long) = (0xFF000000 or rgb).toInt()

        paint.shader = LinearGradient(
            0f, 0f, 0f, 150f,
            intArrayOf(color(0x243B6B), color(0x8A5A8C), color(0xF2A66B)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, size.toFloat(), 150f, paint)
        paint.shader = null

        paint.color = color(0xFFE2A8)
        canvas.drawCircle(158f, 118f, 20f, paint)

        fun ridge(rgb: Long, vararg points: Float) {
            val path = Path().apply {
                moveTo(0f, size.toFloat())
                var i = 0
                while (i < points.size) {
                    lineTo(points[i], points[i + 1])
                    i += 2
                }
                lineTo(size.toFloat(), size.toFloat())
                close()
            }
            paint.color = color(rgb)
            canvas.drawPath(path, paint)
        }
        ridge(0x5A4A78, 0f, 132f, 40f, 104f, 78f, 128f, 120f, 92f, 170f, 130f, 210f, 108f, 240f, 126f)
        ridge(0x2E3558, 0f, 150f, 52f, 126f, 96f, 150f, 150f, 120f, 200f, 148f, 240f, 136f)

        paint.shader = LinearGradient(
            0f, 150f, 0f, size.toFloat(),
            intArrayOf(color(0xC98A6E), color(0x35416B), color(0x161C33)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 150f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null

        // Reflection of the sun on the water.
        paint.color = color(0xFFE2A8)
        paint.alpha = 150
        for (i in 0 until 6) {
            val y = 158f + i * 11f
            val half = 16f - i * 2f
            canvas.drawRoundRect(158f - half, y, 158f + half, y + 3f, 2f, 2f, paint)
        }
        return bitmap
    }

    private val sampleMedia = MediaState(
        available = true,
        playerName = "Música",
        playback = PlaybackState.Playing,
        rate = 1f,
        elapsedSeconds = 48.0,
        volume = 0.5f,
        title = "Maré Alta",
        artist = "Lia Monteiro",
        album = "Litoral",
        durationSeconds = 215.0,
        commands = setOf(
            RemoteCommand.Play,
            RemoteCommand.Pause,
            RemoteCommand.TogglePlayPause,
            RemoteCommand.NextTrack,
            RemoteCommand.PreviousTrack,
            RemoteCommand.VolumeUp,
            RemoteCommand.VolumeDown,
        ),
    )

    private val sampleNotification = IphoneNotification(
        uid = SAMPLE_NOTIFICATION_UID,
        category = AncsCategory.Social,
        flags = 0,
        appId = "com.apple.MobileSMS",
        appName = "Mensagens",
        title = "Ana",
        subtitle = "",
        message = "Chego em 10 minutos. Pode descer?",
        positiveLabel = "Marcar lida",
        negativeLabel = "Dispensar",
    )

    private val sampleCall = IphoneNotification(
        uid = SAMPLE_CALL_UID,
        category = AncsCategory.IncomingCall,
        flags = 0,
        appId = "com.apple.mobilephone",
        appName = "Telefone",
        title = "Mãe",
        subtitle = "",
        message = "Chamada recebida",
        positiveLabel = "Atender",
        negativeLabel = "Recusar",
    )

    private fun todayAt(hour: Int, minute: Int): Long =
        LocalDate.now().atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
