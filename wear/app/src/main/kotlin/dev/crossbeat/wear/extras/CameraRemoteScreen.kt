package dev.crossbeat.wear.extras

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.crossbeat.protocol.v1.CameraResult
import dev.crossbeat.protocol.v1.CameraState
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.wear.AppGraph
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ams.RemoteCommand
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.link.LinkStatusBus
import dev.crossbeat.wear.link.LinkSummary
import dev.crossbeat.wear.ui.Chip
import dev.crossbeat.wear.ui.ChipStyle
import dev.crossbeat.wear.ui.MinTouchTarget
import dev.crossbeat.wear.ui.Notice
import dev.crossbeat.wear.ui.RoundIconButton
import dev.crossbeat.wear.ui.Warning
import dev.crossbeat.wear.ui.screenScale
import dev.crossbeat.wear.ui.theme.CrossbeatColors
import dev.crossbeat.wear.ui.touchScaled
import kotlinx.coroutines.delay

/**
 * Camera remote (spec 005, US3). Two modes, switched at the top of the screen:
 *
 * - "Câmera do iPhone" (default, FR-009): the shutter sends the AMS VolumeUp command, which
 *   Apple's Camera app takes as its shutter button. It needs only the link with the iPhone. The
 *   timer counts on the watch. There is no preview: iOS shows the Camera viewfinder to no other app.
 * - "Câmera do Crossbeat" (FR-010): the camera of the Crossbeat iPhone app, over the Crossbeat
 *   channel, with the live preview behind the controls. OPEN is sent when the mode is chosen,
 *   PREVIEW_ON when the iPhone says its camera is ready and the screen is visible, PREVIEW_OFF
 *   when the screen is hidden and CLOSE when the mode is left.
 *
 * The rules live in [CameraController]; this file only draws.
 */
@Composable
fun CameraRemoteScreen() {
    val channelState by ExtrasModule.channelState.collectAsStateWithLifecycle()
    val availability = featureAvailability(channelState, Capability.CAPABILITY_CAMERA)
    val link by LinkStatusBus.summary.collectAsStateWithLifecycle()
    val media by LinkModule.ams.state.collectAsStateWithLifecycle()
    val camera by CameraRemote.state.collectAsStateWithLifecycle()
    val frame by CameraRemote.preview.collectAsStateWithLifecycle()
    // Process scope: PREVIEW_OFF and CLOSE are sent after the screen is gone.
    val controller = remember {
        CameraController(
            scope = AppGraph.scope,
            sendVolumeUp = { LinkModule.ams.send(RemoteCommand.VolumeUp) },
            sendCommand = { ExtrasModule.send(it) },
            onPreviewRequested = CameraRemote::previewRequested,
            onOpening = CameraRemote::clear,
        )
    }
    val ui by controller.ui.collectAsStateWithLifecycle()

    val available = availability == FeatureAvailability.AVAILABLE
    LaunchedEffect(available) { controller.setAvailable(available) }
    // The iPhone only streams the preview once its camera runs: PREVIEW_ON follows `ready`.
    val ready = camera?.ready == true
    LaunchedEffect(ready) { controller.setReady(ready) }
    // Resumed = in front and lit: the activity is paused in ambient mode and in the background.
    LifecycleResumeEffect(Unit) {
        controller.setVisible(true)
        onPauseOrDispose { controller.setVisible(false) }
    }
    DisposableEffect(Unit) { onDispose { controller.leave() } }

    CameraContent(
        ui = ui,
        // AMS subscribed on a live link: all the "Câmera do iPhone" mode needs.
        iphoneReady = link == LinkSummary.CONNECTED && media.available,
        availability = availability,
        camera = camera,
        preview = remember(frame) { frame?.asImageBitmap() },
        actions = CameraActions(
            onMode = controller::selectMode,
            onShutter = controller::shutter,
            onTimer = controller::nextTimer,
            onSwitchCamera = controller::switchCamera,
            onRetry = controller::retry,
        ),
    )
}

internal class CameraActions(
    val onMode: (CameraMode) -> Unit = {},
    val onShutter: () -> Unit = {},
    val onTimer: () -> Unit = {},
    val onSwitchCamera: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

/** The camera screen for a given state; stateless, so the debug demo mode can show it too. */
@Composable
internal fun CameraContent(
    ui: CameraUi,
    iphoneReady: Boolean,
    availability: FeatureAvailability,
    camera: CameraState?,
    preview: ImageBitmap?,
    actions: CameraActions,
) {
    val available = availability == FeatureAvailability.AVAILABLE
    when {
        ui.mode == CameraMode.IPHONE -> IphoneCamera(ui, iphoneReady, actions)
        available && camera?.ready == true -> Viewfinder(ui, camera, preview, actions)
        else -> CrossbeatCameraNotReady(ui, availability, camera, actions)
    }
}

/** "Câmera do iPhone": one big shutter, the timer and what to expect. */
@Composable
private fun IphoneCamera(ui: CameraUi, iphoneReady: Boolean, actions: CameraActions) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { ModeSwitch(ui.mode, actions.onMode) }
            item {
                Text(
                    text = ExtrasText.CAMERA_NATIVE_HINT,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!iphoneReady) item { Warning(ExtrasText.OUT_OF_RANGE) }
            val countdown = ui.countdown
            if (countdown != null) {
                item {
                    Text(
                        text = countdown.toString(),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                item { Chip(ExtrasText.CAMERA_NATIVE_CANCEL, onClick = actions.onShutter, centered = true) }
            } else {
                item {
                    Chip(
                        label = ExtrasText.CAMERA_NATIVE_SHUTTER,
                        onClick = actions.onShutter,
                        modifier = Modifier.height(64.dp),
                        style = ChipStyle.Primary,
                        icon = R.drawable.ic_menu_camera,
                        enabled = iphoneReady,
                    )
                }
                item { TimerButton(ui.timer, actions.onTimer) }
            }
            when (ui.feedback) {
                ShutterFeedback.SENT -> item { Notice(ExtrasText.CAMERA_SENT, color = CrossbeatColors.Success) }
                ShutterFeedback.REJECTED -> {
                    item { Warning(ExtrasText.CAMERA_REJECTED) }
                    item {
                        Chip(ExtrasText.CAMERA_USE_CROSSBEAT, onClick = { actions.onMode(CameraMode.CROSSBEAT) })
                    }
                }
                ShutterFeedback.NONE -> Unit
            }
            item { Notice(ExtrasText.CAMERA_NATIVE_VIDEO) }
            item { Notice(ExtrasText.CAMERA_NATIVE_NO_PREVIEW) }
        }
    }
}

/** "Câmera do Crossbeat" before the iPhone says the camera is ready. */
@Composable
private fun CrossbeatCameraNotReady(
    ui: CameraUi,
    availability: FeatureAvailability,
    camera: CameraState?,
    actions: CameraActions,
) {
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { ModeSwitch(ui.mode, actions.onMode) }
            when {
                availability != FeatureAvailability.AVAILABLE -> item { ExtrasNotice(availability.message().orEmpty()) }
                cameraNeedsAppOpen(camera, ui.graceElapsed) -> {
                    item { ExtrasNotice(ExtrasText.CAMERA_OPEN_APP) }
                    item { Chip(ExtrasText.CAMERA_RETRY, onClick = actions.onRetry, centered = true) }
                }
                else -> item { ExtrasNotice(ExtrasText.CAMERA_WAITING) }
            }
        }
    }
}

/**
 * "Câmera do Crossbeat", ready: the live preview fills the round screen and the controls sit on
 * a dark scrim, so they stay legible over any image.
 */
@Composable
private fun Viewfinder(ui: CameraUi, camera: CameraState, preview: ImageBitmap?, actions: CameraActions) {
    val scale = screenScale()
    val thumbnail = rememberThumbnail(camera)
    // With a preview the last photo shows for a moment after each capture; without one it stays.
    var thumbnailFresh by remember { mutableStateOf(false) }
    LaunchedEffect(thumbnail) {
        if (thumbnail != null) {
            thumbnailFresh = true
            delay(THUMBNAIL_MS)
            thumbnailFresh = false
        }
    }
    ScreenScaffold {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(MaterialTheme.colorScheme.background)) {
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = ExtrasText.CAMERA_PREVIEW,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(scrim))
            }
            ModeSwitch(
                mode = ui.mode,
                onMode = actions.onMode,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 26.dp * scale),
            )
            if (thumbnail != null && (preview == null || thumbnailFresh)) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = ExtrasText.CAMERA_THUMBNAIL,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.align(Alignment.Center).size(64.dp * scale).clip(CircleShape),
                )
            }
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp * scale),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = listOfNotNull(
                        if (camera.front) ExtrasText.CAMERA_FRONT else ExtrasText.CAMERA_BACK,
                        resultLabel(camera.last_result),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyExtraSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                // Top-aligned: the side buttons sit higher than the shutter, away from the round edge.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp * scale),
                    verticalAlignment = Alignment.Top,
                ) {
                    TimerRoundButton(ui.timer, actions.onTimer)
                    RoundIconButton(
                        icon = R.drawable.ic_menu_camera,
                        contentDescription = ExtrasText.CAMERA_SHUTTER,
                        onClick = actions.onShutter,
                        size = SHUTTER.touchScaled(scale),
                        containerColor = MaterialTheme.colorScheme.onSurface,
                        contentColor = CrossbeatColors.Night,
                        iconSize = 28.dp,
                    )
                    RoundIconButton(
                        icon = R.drawable.ic_camera_switch,
                        contentDescription = ExtrasText.CAMERA_SWITCH,
                        onClick = actions.onSwitchCamera,
                        size = MinTouchTarget,
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

/** Two options in one pill: which camera the watch triggers. */
@Composable
private fun ModeSwitch(mode: CameraMode, onMode: (CameraMode) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .selectableGroup(),
        ) {
            ModeOption(ExtrasText.CAMERA_MODE_IPHONE, ExtrasText.CAMERA_MODE_IPHONE_DESC, mode == CameraMode.IPHONE) {
                onMode(CameraMode.IPHONE)
            }
            ModeOption(ExtrasText.CAMERA_MODE_CROSSBEAT, ExtrasText.CAMERA_MODE_CROSSBEAT_DESC, mode == CameraMode.CROSSBEAT) {
                onMode(CameraMode.CROSSBEAT)
            }
        }
    }
}

@Composable
private fun ModeOption(label: String, description: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = MODE_OPTION_WIDTH, height = MinTouchTarget)
            .clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** Timer selector of the list layout: 0, 3 or 10 s. */
@Composable
private fun TimerButton(timer: CameraTimer, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CompactButton(
            onClick = onClick,
            colors = ButtonDefaults.filledTonalButtonColors(),
            label = { Text(timerLabel(timer)) },
        )
    }
}

/** Timer selector over the viewfinder: the clock icon when off, the seconds when set. */
@Composable
private fun TimerRoundButton(timer: CameraTimer, onClick: () -> Unit) {
    if (timer == CameraTimer.OFF) {
        RoundIconButton(
            icon = R.drawable.ic_timer,
            contentDescription = timerLabel(timer),
            onClick = onClick,
            size = MinTouchTarget,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
    } else {
        val description = timerLabel(timer)
        FilledIconButton(
            onClick = onClick,
            modifier = Modifier.size(MinTouchTarget).semantics { contentDescription = description },
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
        ) {
            Text("${timer.seconds}s", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun rememberThumbnail(state: CameraState?): ImageBitmap? {
    val bytes = state?.thumbnail_jpeg
    return remember(bytes) {
        if (bytes == null || bytes.size == 0) {
            null
        } else {
            val array = bytes.toByteArray()
            BitmapFactory.decodeByteArray(array, 0, array.size)?.asImageBitmap()
        }
    }
}

private fun timerLabel(timer: CameraTimer): String =
    if (timer == CameraTimer.OFF) ExtrasText.CAMERA_TIMER_OFF else "${ExtrasText.CAMERA_TIMER} ${timer.seconds} s"

private fun resultLabel(result: CameraResult?): String? = when (result) {
    CameraResult.CAMERA_RESULT_SAVED -> ExtrasText.CAMERA_SAVED
    CameraResult.CAMERA_RESULT_FAILED -> ExtrasText.CAMERA_FAILED
    CameraResult.CAMERA_RESULT_NOT_AUTHORIZED -> ExtrasText.CAMERA_NOT_AUTHORIZED
    else -> null
}

/** Dark at the top (mode switch, time) and at the bottom (controls), clear in the middle. */
private val scrim = Brush.verticalGradient(
    0f to CrossbeatColors.Black.copy(alpha = 0.78f),
    0.38f to CrossbeatColors.Black.copy(alpha = 0f),
    0.52f to CrossbeatColors.Black.copy(alpha = 0f),
    0.78f to CrossbeatColors.Black.copy(alpha = 0.72f),
    1f to CrossbeatColors.Black.copy(alpha = 0.86f),
)

private val SHUTTER = 60.dp
private val MODE_OPTION_WIDTH = 76.dp
private const val THUMBNAIL_MS = 3_000L
