package dev.crossbeat.wear.ui

import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ScreenScaffold
import dev.crossbeat.wear.R
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.ui.theme.CrossbeatColors

/**
 * Pairing (US1): explains and asks for the Bluetooth and notification permissions, lists the
 * iPhones that advertise the Crossbeat service and pairs with the chosen one.
 */
@Composable
fun PairingScreen(onPairing: () -> Unit) {
    val context = LocalContext.current
    var missing by remember { mutableStateOf(Permissions.missing(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        missing = Permissions.missing(context)
    }
    val listState = rememberTransformingLazyColumnState()

    if (missing.isNotEmpty()) {
        ScreenScaffold(scrollState = listState) { contentPadding ->
            TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
                item { ScreenTitle(stringResource(R.string.permissions_title)) }
                item { Notice(stringResource(R.string.permissions_explanation)) }
                item {
                    Chip(
                        label = stringResource(R.string.action_allow),
                        onClick = { launcher.launch(Permissions.LINK) },
                        style = ChipStyle.Primary,
                        centered = true,
                    )
                }
            }
        }
        return
    }

    val bluetoothOn = remember { isBluetoothOn(context) }
    val found by LinkModule.scanner.found.collectAsStateWithLifecycle()
    val scanning by LinkModule.scanner.scanning.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        LinkModule.scanner.start()
        onDispose { LinkModule.scanner.stop() }
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { ScreenTitle(stringResource(R.string.pair_title)) }
            if (!bluetoothOn) {
                item { Warning(stringResource(R.string.pair_bluetooth_off)) }
            }
            item { Notice(stringResource(R.string.pair_hint)) }
            items(found, key = { it.address }) { iphone ->
                val name = iphone.name.ifBlank { stringResource(R.string.pair_unnamed_iphone) }
                Chip(
                    label = name,
                    onClick = {
                        LinkModule.scanner.stop()
                        LinkModule.controller.pair(iphone.address, name)
                        onPairing()
                    },
                    icon = R.drawable.ic_phone,
                    iconTint = CrossbeatColors.Blue,
                    secondaryLabel = stringResource(R.string.pair_signal, iphone.rssi),
                    labelMaxLines = 1,
                )
            }
            if (scanning) {
                item { CircularProgressIndicator(modifier = Modifier.padding(8.dp)) }
                if (found.isEmpty()) item { Notice(stringResource(R.string.pair_searching)) }
            } else {
                if (found.isEmpty()) item { Notice(stringResource(R.string.pair_none_found)) }
                item {
                    Chip(
                        label = stringResource(R.string.action_search_again),
                        onClick = { LinkModule.scanner.start() },
                        style = ChipStyle.Primary,
                        centered = true,
                    )
                }
            }
        }
    }
}

private fun isBluetoothOn(context: Context): Boolean =
    context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
