package dev.crossbeat.bridge.ui

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.crossbeat.bridge.KindState
import dev.crossbeat.bridge.R
import dev.crossbeat.bridge.SdkStatus
import dev.crossbeat.bridge.SyncStatus
import dev.crossbeat.bridge.model.HealthKind
import dev.crossbeat.bridge.ui.theme.CrossbeatColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The only screen of the bridge, in the card/list language of the Crossbeat reference: a status
 * card, notices for what still has to be fixed, the last read of each data type and the primary
 * action pinned at the bottom.
 */
@Composable
fun BridgeScreen(
    state: BridgeUiState,
    onGrantPermissions: () -> Unit,
    onCheckWatch: () -> Unit,
    onSyncNow: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            SyncBar(
                syncing = state.syncing,
                enabled = !state.syncing && state.sdkStatus == SdkStatus.AVAILABLE,
                onSyncNow = onSyncNow,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .semantics { heading() },
            )
            StatusCard(state)
            Notices(state, onGrantPermissions, onCheckWatch)
            LastReadSection(state.kinds)
        }
    }
}

// --- Status card -------------------------------------------------------------------------------

private enum class Tone { GOOD, NEUTRAL, BAD }

private val BridgeUiState.sdkMissing: Boolean
    get() = !sdkBundled || sdkStatus == SdkStatus.SDK_MISSING

private val BridgeUiState.allGranted: Boolean
    get() = granted.containsAll(HealthKind.entries)

@Composable
private fun StatusCard(state: BridgeUiState) {
    val ready = state.sdkStatus == SdkStatus.AVAILABLE && state.allGranted && state.watchReachable == true
    val checking = state.sdkStatus == null || state.watchReachable == null
    val (title, body) = when {
        state.sdkMissing -> R.string.status_sdk_missing_title to R.string.status_sdk_missing_body
        ready -> R.string.status_ready_title to R.string.status_ready_body
        checking -> R.string.status_checking_title to R.string.status_checking_body
        else -> R.string.status_attention_title to R.string.status_attention_body
    }
    Card(contentPadding = 24.dp, spacing = 16.dp) {
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CrossbeatSymbol(Modifier.size(56.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        val (sdkText, sdkTone) = sdkValue(state)
        StatusRow(R.string.row_samsung_health, stringResource(sdkText), sdkTone)

        val total = HealthKind.entries.size
        when {
            state.sdkStatus == null && !state.sdkMissing ->
                StatusRow(R.string.row_permissions, stringResource(R.string.value_checking), Tone.NEUTRAL)
            state.allGranted ->
                StatusRow(R.string.row_permissions, stringResource(R.string.permissions_all_granted), Tone.GOOD)
            else -> StatusRow(
                R.string.row_permissions,
                stringResource(R.string.permissions_count, state.granted.size, total),
                // Without Samsung Health there is nothing to grant yet: not an error of its own.
                if (state.sdkStatus == SdkStatus.AVAILABLE) Tone.BAD else Tone.NEUTRAL,
            )
        }

        when (state.watchReachable) {
            null -> StatusRow(R.string.row_watch, stringResource(R.string.value_checking), Tone.NEUTRAL)
            true -> StatusRow(R.string.row_watch, stringResource(R.string.watch_value_reachable), Tone.GOOD)
            false -> StatusRow(R.string.row_watch, stringResource(R.string.watch_value_unreachable), Tone.BAD)
        }
    }
}

private fun sdkValue(state: BridgeUiState): Pair<Int, Tone> = when {
    state.sdkMissing -> R.string.sdk_value_missing to Tone.BAD
    else -> when (state.sdkStatus) {
        null -> R.string.value_checking to Tone.NEUTRAL
        SdkStatus.AVAILABLE -> R.string.sdk_value_available to Tone.GOOD
        SdkStatus.SDK_MISSING -> R.string.sdk_value_missing to Tone.BAD
        SdkStatus.NOT_INSTALLED -> R.string.sdk_value_not_installed to Tone.BAD
        SdkStatus.OUTDATED -> R.string.sdk_value_outdated to Tone.BAD
        SdkStatus.DISABLED -> R.string.sdk_value_disabled to Tone.BAD
        SdkStatus.NOT_INITIALIZED -> R.string.sdk_value_not_initialized to Tone.BAD
        SdkStatus.ERROR -> R.string.sdk_value_error to Tone.BAD
    }
}

@Composable
private fun StatusRow(@StringRes label: Int, value: String, tone: Tone) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TonedText(value, tone, MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
    }
}

/**
 * A state in words. Good news is green; bad news keeps the main text color and gets a red mark,
 * because the red token does not reach 4.5:1 on a card (see [CrossbeatColors]).
 */
@Composable
private fun TonedText(text: String, tone: Tone, style: TextStyle, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (tone == Tone.BAD) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.error, CircleShape),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = style,
            color = when (tone) {
                Tone.GOOD -> CrossbeatColors.Success
                Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                Tone.BAD -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

// --- Notices -----------------------------------------------------------------------------------

@Composable
private fun Notices(state: BridgeUiState, onGrantPermissions: () -> Unit, onCheckWatch: () -> Unit) {
    if (state.sdkMissing) {
        Notice(stringResource(R.string.sdk_missing_title)) {
            NoticeText(R.string.sdk_missing_body)
            NoticeText(R.string.sdk_missing_step_download)
            NoticeText(R.string.sdk_missing_step_libs)
            NoticeText(R.string.sdk_missing_step_build)
            NoticeText(R.string.sdk_missing_step_dev_mode)
        }
    } else {
        val problem = when (state.sdkStatus) {
            SdkStatus.NOT_INSTALLED -> R.string.sdk_not_installed
            SdkStatus.OUTDATED -> R.string.sdk_outdated
            SdkStatus.DISABLED -> R.string.sdk_disabled
            SdkStatus.NOT_INITIALIZED -> R.string.sdk_not_initialized
            SdkStatus.ERROR -> R.string.sdk_error
            else -> null
        }
        if (problem != null) {
            Notice(stringResource(R.string.row_samsung_health)) { NoticeText(problem) }
        }
        if (state.sdkStatus != null && !state.allGranted) {
            val separator = stringResource(R.string.list_separator)
            val missing = HealthKind.entries.filter { it !in state.granted }.map { stringResource(it.label()) }
            Notice(stringResource(R.string.permissions_missing_title)) {
                Text(
                    stringResource(R.string.permissions_missing_body, missing.joinToString(separator)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NeutralButton(R.string.grant_permissions, onGrantPermissions)
            }
        }
        // Reads fail without it while the app is not a Samsung partner app (README).
        val readFailed = state.kinds.values.any { it.lastRun?.status == SyncStatus.READ_FAILED }
        if (state.sdkStatus == SdkStatus.AVAILABLE && (readFailed || state.granted.isEmpty())) {
            Notice(stringResource(R.string.dev_mode_title)) { NoticeText(R.string.sdk_dev_mode_hint) }
        }
    }
    if (state.watchReachable == false) {
        Notice(stringResource(R.string.watch_unreachable_title)) {
            NoticeText(R.string.watch_unreachable)
            NeutralButton(R.string.check_again, onCheckWatch)
        }
    }
}

@Composable
private fun Notice(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(contentPadding = 20.dp, spacing = 8.dp) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun NoticeText(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Secondary action inside a card. 52 dp high: above the 48 dp minimum touch target. */
@Composable
private fun NeutralButton(@StringRes text: Int, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(stringResource(text), style = MaterialTheme.typography.labelLarge)
    }
}

// --- Last read ---------------------------------------------------------------------------------

@Composable
private fun LastReadSection(kinds: Map<HealthKind, KindState>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.section_last_sync).uppercase(currentLocale()),
            style = MaterialTheme.typography.labelMedium,
            color = CrossbeatColors.Text3,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .semantics { heading() },
        )
        Card(contentPadding = 0.dp, spacing = 0.dp) {
            HealthKind.entries.forEachIndexed { index, kind ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                LastReadRow(kind, kinds[kind])
            }
        }
    }
}

@Composable
private fun LastReadRow(kind: HealthKind, kindState: KindState?) {
    val run = kindState?.lastRun
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(kind.label()),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (run != null) {
                Text(
                    relativeTime(run.at),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (run == null) {
            Text(
                stringResource(R.string.never_synced),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        val status = stringResource(run.status.label())
        val detail = when {
            run.readCount <= 0 -> null
            run.ackedCount >= run.readCount ->
                pluralStringResource(R.plurals.items_count, run.readCount, run.readCount)
            else -> pluralStringResource(R.plurals.acked_of_read, run.ackedCount, run.ackedCount, run.readCount)
        }
        TonedText(
            text = if (detail == null) status else stringResource(R.string.status_with_detail, status, detail),
            tone = run.status.tone(),
            style = MaterialTheme.typography.bodySmall,
        )
        // After a failure, say how far the data is known to have reached the watch.
        val watermark = kindState?.watermark
        if (run.status.tone() == Tone.BAD && watermark != null) {
            Text(
                stringResource(R.string.watermark_at, relativeTime(watermark)),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = CrossbeatColors.Text3,
            )
        }
    }
}

// --- Primary action ----------------------------------------------------------------------------

@Composable
private fun SyncBar(syncing: Boolean, enabled: Boolean, onSyncNow: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Button(
            onClick = onSyncNow,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            if (syncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = LocalContentColor.current,
                    trackColor = MaterialTheme.colorScheme.outline,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                stringResource(if (syncing) R.string.syncing else R.string.sync_now),
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

// --- Shared pieces -----------------------------------------------------------------------------

/** Reference card: 24 dp corners on the surface color, no elevation. */
@Composable
private fun Card(
    contentPadding: androidx.compose.ui.unit.Dp,
    spacing: androidx.compose.ui.unit.Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surface)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

@StringRes
private fun HealthKind.label(): Int = when (this) {
    HealthKind.SLEEP -> R.string.kind_sleep
    HealthKind.SPO2 -> R.string.kind_spo2
    HealthKind.WORKOUT -> R.string.kind_workout
    HealthKind.ACTIVE_CALORIES -> R.string.kind_active_calories
}

@StringRes
private fun SyncStatus.label(): Int = when (this) {
    SyncStatus.OK -> R.string.status_ok
    SyncStatus.NOTHING_NEW -> R.string.status_nothing_new
    SyncStatus.SDK_UNAVAILABLE -> R.string.status_sdk_unavailable
    SyncStatus.NO_PERMISSION -> R.string.status_no_permission
    SyncStatus.READ_FAILED -> R.string.status_read_failed
    SyncStatus.WATCH_UNREACHABLE -> R.string.status_watch_unreachable
    SyncStatus.ACK_TIMEOUT -> R.string.status_ack_timeout
    SyncStatus.SEND_FAILED -> R.string.status_send_failed
    SyncStatus.PARTIAL_ACK -> R.string.status_partial_ack
}

/** Preconditions already flagged in the status card stay neutral here; real failures are bad. */
private fun SyncStatus.tone(): Tone = when (this) {
    SyncStatus.OK -> Tone.GOOD
    SyncStatus.NOTHING_NEW, SyncStatus.SDK_UNAVAILABLE, SyncStatus.NO_PERMISSION -> Tone.NEUTRAL
    SyncStatus.READ_FAILED,
    SyncStatus.WATCH_UNREACHABLE,
    SyncStatus.ACK_TIMEOUT,
    SyncStatus.SEND_FAILED,
    SyncStatus.PARTIAL_ACK,
    -> Tone.BAD
}

@Composable
private fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

/** "Hoje, 09:40", "Ontem, 22:10" or "25 de nov., 22:10", in the device's time zone. */
@Composable
private fun relativeTime(instant: Instant): String {
    val locale = currentLocale()
    val zone = ZoneId.systemDefault()
    val dateTime = instant.atZone(zone)
    val today = LocalDate.now(zone)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(dateTime)
    return when (dateTime.toLocalDate()) {
        today -> stringResource(R.string.time_today, time)
        today.minusDays(1) -> stringResource(R.string.time_yesterday, time)
        else -> {
            val pattern = DateFormat.getBestDateTimePattern(locale, "dMMM")
            stringResource(R.string.time_on_date, DateTimeFormatter.ofPattern(pattern, locale).format(dateTime), time)
        }
    }
}
