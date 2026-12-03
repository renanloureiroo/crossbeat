package dev.crossbeat.wear.extras

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.crossbeat.wear.ui.Chip
import dev.crossbeat.wear.ui.ChipStyle
import dev.crossbeat.wear.ui.CrossbeatMark
import dev.crossbeat.wear.ui.theme.CrossbeatTheme

/**
 * Full screen shown while the iPhone looks for the watch. Opened by [FindWatchAlarm]; closes when
 * the alarm stops (timeout, "Parar" here, or `FindDevice(ring = false)` from the iPhone).
 * Dismissing it (swipe or back) stops the alarm too.
 */
class FindWatchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (!FindWatchAlarm.ringing.value) {
            finish()
            return
        }
        setContent {
            CrossbeatTheme {
                val ringing by FindWatchAlarm.ringing.collectAsStateWithLifecycle()
                LaunchedEffect(ringing) { if (!ringing) finish() }
                FindWatchContent(onStop = {
                    FindWatchAlarm.stop()
                    finish()
                })
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations) FindWatchAlarm.stop()
        super.onDestroy()
    }
}

@Composable
private fun FindWatchContent(onStop: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CrossbeatMark(width = 36.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = ExtrasText.FIND_WATCH_TITLE,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = ExtrasText.FIND_WATCH_BODY,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Chip(
            label = ExtrasText.FIND_WATCH_STOP,
            onClick = onStop,
            modifier = Modifier.height(60.dp),
            style = ChipStyle.Danger,
            centered = true,
        )
    }
}
