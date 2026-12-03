package dev.crossbeat.wear.call

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ancs.AncsAction
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.ui.RoundIconButton
import dev.crossbeat.wear.ui.screenScale
import dev.crossbeat.wear.ui.theme.CrossbeatColors
import dev.crossbeat.wear.ui.theme.CrossbeatTheme
import dev.crossbeat.wear.ui.touchScaled
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Full-screen incoming call (spec 002 US3, FR-008): caller from the ANCS title, Atender sends the
 * Positive action and Recusar the Negative one. The screen closes by itself when the ANCS
 * notification is removed (call answered, declined or ended on the iPhone). Audio stays on the iPhone.
 */
class IncomingCallActivity : ComponentActivity() {
    private var uid: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        uid = intent.getIntExtra(EXTRA_UID, 0)
        if (!intent.hasExtra(EXTRA_UID)) {
            finish()
            return
        }
        // Close when the call notification is gone from the iPhone.
        lifecycleScope.launch {
            LinkModule.ancs.notifications
                .map { it.containsKey(uid) }
                .distinctUntilChanged()
                .first { present -> !present }
            finish()
        }
        setContent {
            CrossbeatTheme {
                // AppScaffold: the time stays visible at the top during a call.
                AppScaffold {
                    CallScreen(
                        uid = uid,
                        onAnswer = { act(AncsAction.Positive) },
                        onDecline = { act(AncsAction.Negative) },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(EXTRA_UID) && intent.getIntExtra(EXTRA_UID, 0) != uid) {
            // Another call replaced the first one: restart with the new UID.
            finish()
            startActivity(intent)
        }
    }

    override fun onStart() {
        super.onStart()
        ring(true)
    }

    override fun onStop() {
        ring(false)
        super.onStop()
    }

    private fun act(action: AncsAction) {
        ring(false)
        lifecycleScope.launch {
            LinkModule.ancs.performAction(uid, action)
            LinkModule.presenter.remove(uid)
            LinkModule.ancs.forgetLocally(uid)
            finish()
        }
    }

    private fun ring(on: Boolean) {
        val vibrator = getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        if (on) {
            vibrator.vibrate(
                VibrationEffect.createWaveform(RING_PATTERN, 0),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_RINGTONE),
            )
        } else {
            vibrator.cancel()
        }
    }

    companion object {
        private const val EXTRA_UID = "uid"
        private val RING_PATTERN = longArrayOf(0, 800, 700)

        fun intent(context: Context, uid: Int): Intent =
            Intent(context, IncomingCallActivity::class.java).putExtra(EXTRA_UID, uid)
    }
}

@Composable
private fun CallScreen(uid: Int, onAnswer: () -> Unit, onDecline: () -> Unit) {
    val notifications by LinkModule.ancs.notifications.collectAsStateWithLifecycle()
    val call = notifications[uid]
    val unknown = stringResource(R.string.call_unknown_caller)
    val caller = call?.title?.ifBlank { call.subtitle }?.ifBlank { unknown } ?: unknown
    CallContent(caller = caller, onAnswer = onAnswer, onDecline = onDecline)
}

/** The call screen for a given caller; stateless, so the debug demo mode can show it too. */
@Composable
internal fun CallContent(caller: String, onAnswer: () -> Unit, onDecline: () -> Unit) {
    val scale = screenScale()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.call_incoming),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = caller,
            // Short names get the display size; long ones must still fit the round screen.
            style = if (caller.length <= SHORT_NAME) MaterialTheme.typography.displayMedium else MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = if (caller.length <= SHORT_NAME) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.call_audio_hint),
            style = MaterialTheme.typography.bodyExtraSmall,
            color = CrossbeatColors.Text3,
        )
        Spacer(Modifier.height(10.dp * scale))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp * scale)) {
            CallAction(
                label = stringResource(R.string.call_decline),
                icon = R.drawable.ic_close,
                containerColor = CrossbeatColors.Danger,
                contentColor = CrossbeatColors.White,
                size = CALL_BUTTON.touchScaled(scale),
                onClick = onDecline,
            )
            CallAction(
                label = stringResource(R.string.call_answer),
                icon = R.drawable.ic_phone,
                containerColor = CrossbeatColors.Success,
                contentColor = CrossbeatColors.Night,
                size = CALL_BUTTON.touchScaled(scale),
                onClick = onAnswer,
            )
        }
    }
}

/** Round button with its label under it. The label is the button's description, not read twice. */
@Composable
private fun CallAction(
    label: String,
    icon: Int,
    containerColor: Color,
    contentColor: Color,
    size: Dp,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RoundIconButton(
            icon = icon,
            contentDescription = label,
            onClick = onClick,
            size = size,
            containerColor = containerColor,
            contentColor = contentColor,
            iconSize = 30.dp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyExtraSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

private val CALL_BUTTON = 72.dp
private const val SHORT_NAME = 9
