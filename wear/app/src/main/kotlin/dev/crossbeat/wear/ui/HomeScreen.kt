package dev.crossbeat.wear.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ancs.AncsStatus
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.link.LinkState
import dev.crossbeat.wear.link.PairingError
import dev.crossbeat.wear.ui.theme.CrossbeatColors

/** Home: link state (US5), warnings and the main menu. */
@Composable
fun HomeScreen(onNavigate: (String) -> Unit) {
    val context = LocalContext.current
    val link by LinkModule.controller.state.collectAsStateWithLifecycle()
    val ancs by LinkModule.ancs.status.collectAsStateWithLifecycle()
    val paired by LinkModule.store.paired.collectAsStateWithLifecycle(initialValue = null)
    var missingPermissions by remember { mutableStateOf(Permissions.missing(context)) }
    var fullScreenAllowed by remember { mutableStateOf(Permissions.canUseFullScreenIntent(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        missingPermissions = Permissions.missing(context)
        fullScreenAllowed = Permissions.canUseFullScreenIntent(context)
    }

    HomeContent(
        link = link,
        ancs = ancs,
        iphoneName = paired?.name.orEmpty(),
        permissionsMissing = missingPermissions.isNotEmpty(),
        fullScreenAllowed = fullScreenAllowed,
        onNavigate = onNavigate,
        onAllowCallScreen = {
            // The button only exists on Android 14+, where full-screen intents became restricted.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, "package:${context.packageName}".toUri()),
                )
            }
        },
    )
}

/** The home screen for a given state; stateless, so the debug demo mode can show it too. */
@Composable
internal fun HomeContent(
    link: LinkState,
    ancs: AncsStatus,
    iphoneName: String,
    permissionsMissing: Boolean,
    fullScreenAllowed: Boolean,
    onNavigate: (String) -> Unit,
    onAllowCallScreen: () -> Unit,
) {
    val hasIphone = link !is LinkState.NotPaired && link != LinkState.BondLost
    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { LinkStatus(link, iphoneName) }

            if (link is LinkState.Connected && ancs == AncsStatus.NotAuthorized) {
                item { Warning(stringResource(R.string.warning_ancs_not_authorized)) }
            }
            if (hasIphone && permissionsMissing) {
                item { Warning(stringResource(R.string.warning_permissions)) }
                item { Chip(stringResource(R.string.action_grant_permissions), onClick = { onNavigate(Routes.PAIR) }) }
            }
            if (hasIphone && !fullScreenAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                item { Warning(stringResource(R.string.warning_full_screen)) }
                item { Chip(stringResource(R.string.action_allow_call_screen), onClick = onAllowCallScreen) }
            }

            if (!hasIphone) {
                item {
                    Chip(
                        label = stringResource(if (link == LinkState.BondLost) R.string.action_pair_again else R.string.action_pair),
                        onClick = { onNavigate(Routes.PAIR) },
                        style = ChipStyle.Primary,
                        icon = R.drawable.ic_phone,
                    )
                }
            }
            if (hasIphone) {
                item {
                    MenuChip(R.string.menu_music, R.drawable.ic_menu_music, MenuTint.Iphone) { onNavigate(Routes.MEDIA) }
                }
            }
            item { MenuChip(R.string.menu_health, R.drawable.ic_menu_health, MenuTint.Highlight) { onNavigate(Routes.HEALTH) } }
            item { MenuChip(R.string.menu_find_phone, R.drawable.ic_menu_find, MenuTint.Highlight) { onNavigate(Routes.FIND) } }
            item { MenuChip(R.string.menu_apps, R.drawable.ic_menu_apps, MenuTint.Iphone) { onNavigate(Routes.APPS) } }
            item { MenuChip(R.string.menu_camera, R.drawable.ic_menu_camera, MenuTint.Iphone) { onNavigate(Routes.CAMERA) } }
            item { MenuChip(R.string.menu_contacts, R.drawable.ic_menu_contacts, MenuTint.Iphone) { onNavigate(Routes.CONTACTS) } }
            item { MenuChip(R.string.menu_diagnostics, R.drawable.ic_stat_crossbeat, MenuTint.Iphone) { onNavigate(Routes.DIAGNOSTICS) } }
            if (hasIphone || link == LinkState.BondLost) {
                item { MenuChip(R.string.menu_forget, R.drawable.ic_close, MenuTint.Danger) { onNavigate(Routes.FORGET) } }
            }
        }
    }
}

/** The mark, the state in one word and one line of detail. */
@Composable
private fun LinkStatus(link: LinkState, name: String) {
    val context = LocalContext.current
    val iphone = name.ifBlank { stringResource(R.string.pair_unnamed_iphone) }
    val (title, detail) = when (link) {
        is LinkState.NotPaired -> stringResource(R.string.status_not_paired) to when (link.lastError) {
            PairingError.Rejected -> stringResource(R.string.status_pairing_rejected)
            PairingError.ConnectionFailed -> stringResource(R.string.status_pairing_connection_failed)
            null -> stringResource(R.string.status_not_paired_hint)
        }
        is LinkState.Pairing -> stringResource(R.string.status_pairing) to stringResource(R.string.status_pairing_hint)
        LinkState.Connecting -> stringResource(R.string.status_connecting) to iphone
        is LinkState.Connected -> stringResource(R.string.status_connected) to
            stringResource(R.string.status_connected_detail, iphone, formatTime(context, link.since))
        is LinkState.Disconnected -> stringResource(R.string.status_searching) to buildString {
            append(stringResource(R.string.status_disconnected_since, formatTime(context, link.since)))
            if (link.bluetoothOff) append('\n').append(stringResource(R.string.status_bluetooth_off))
        }
        LinkState.BondLost -> stringResource(R.string.status_bond_lost) to stringResource(R.string.status_bond_lost_hint)
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CrossbeatMark(width = 40.dp, active = link is LinkState.Connected)
        Spacer(Modifier.height(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (detail.isNotBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Icon tints of the main menu: blue for what comes from the iPhone, orange for highlights. */
private enum class MenuTint { Iphone, Highlight, Danger }

@Composable
private fun MenuChip(label: Int, icon: Int, tint: MenuTint, onClick: () -> Unit) {
    Chip(
        label = stringResource(label),
        onClick = onClick,
        icon = icon,
        iconTint = when (tint) {
            MenuTint.Iphone -> CrossbeatColors.Blue
            MenuTint.Highlight -> CrossbeatColors.Orange
            MenuTint.Danger -> CrossbeatColors.Danger
        },
    )
}
