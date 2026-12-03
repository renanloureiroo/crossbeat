package dev.crossbeat.wear.health.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.crossbeat.wear.R
import dev.crossbeat.wear.health.HealthModule
import dev.crossbeat.wear.health.HealthPermissions
import dev.crossbeat.wear.health.HealthServicesAvailability
import dev.crossbeat.wear.ui.Chip
import dev.crossbeat.wear.ui.ChipStyle
import dev.crossbeat.wear.ui.LabeledValue
import dev.crossbeat.wear.ui.Notice
import dev.crossbeat.wear.ui.ScreenTitle
import dev.crossbeat.wear.ui.Warning
import dev.crossbeat.wear.ui.theme.CrossbeatColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// User-facing strings (pt-BR). Kept here because health/ owns no resources.
private const val TITLE = "Saúde"
private const val EXPLANATION =
    "O Crossbeat lê frequência cardíaca, passos, calorias, distância e andares medidos pelo " +
        "relógio, inclusive em segundo plano, e envia ao app Saúde do iPhone. Nada sai dos seus aparelhos."
private const val PERMISSIONS_OK = "Permissões concedidas"
private const val PERMISSIONS_MISSING = "Faltam permissões"
private const val PERMISSIONS_DENIED_HINT = "Se o pedido não aparecer, permita nas configurações do relógio."
private const val REQUEST_PERMISSIONS = "Permitir sensores"
private const val REQUEST_BACKGROUND = "Permitir em segundo plano"
private const val UNAVAILABLE = "Indisponível neste relógio"
private const val QUEUE_LABEL = "Na fila"
private const val LAST_ACK_LABEL = "Último envio ao iPhone"
private const val BRIDGE_LABEL = "Samsung Health (bridge)"
private const val NEVER = "nunca"
private const val NOTHING_RECEIVED = "nada recebido"
private const val SYNC_NOW = "Sincronizar agora"

private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM HH:mm")

private fun formatEpoch(epochMs: Long?, empty: String): String =
    epochMs?.let { dateFormat.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) } ?: empty

private data class HealthStatus(
    val missingForeground: List<String> = emptyList(),
    val missingBackground: List<String> = emptyList(),
    val queueSize: Int = 0,
    val lastAckMs: Long? = null,
    val lastBridgeMs: Long? = null,
)

private fun readStatus(context: Context): HealthStatus {
    val queue = HealthModule.queue(context)
    return HealthStatus(
        missingForeground = HealthPermissions.foreground().filterNot { HealthPermissions.isGranted(context, it) },
        missingBackground = HealthPermissions.background().filterNot { HealthPermissions.isGranted(context, it) },
        queueSize = queue.count(),
        lastAckMs = queue.lastAckEpochMs(),
        lastBridgeMs = queue.lastBridgeBatchEpochMs(),
    )
}

/** Health permissions, queue size and last sync (spec 003, FR-009). A destination of the main menu. */
@Composable
fun HealthScreen() {
    val context = LocalContext.current
    val availability by HealthModule.availability.collectAsState()
    var status by remember { mutableStateOf(HealthStatus()) }
    var refresh by remember { mutableIntStateOf(0) }
    var askedOnce by remember { mutableStateOf(false) }

    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        HealthModule.start(context)
        refresh++
    }
    val foregroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        HealthModule.start(context)
        refresh++
        // Background access can only be granted after heart rate is granted, in its own request.
        val heartRateGranted = result[HealthPermissions.heartRate()] == true ||
            HealthPermissions.isGranted(context, HealthPermissions.heartRate())
        val background = HealthPermissions.background().filterNot { HealthPermissions.isGranted(context, it) }
        if (heartRateGranted && background.isNotEmpty()) backgroundLauncher.launch(background.toTypedArray())
    }

    LaunchedEffect(refresh) {
        while (true) {
            status = withContext(Dispatchers.IO) { runCatching { readStatus(context) }.getOrDefault(status) }
            delay(2_000)
        }
    }

    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            item { ScreenTitle(TITLE) }

            if (availability == HealthServicesAvailability.UNAVAILABLE) {
                item { Warning(UNAVAILABLE) }
            }

            val granted = status.missingForeground.isEmpty() && status.missingBackground.isEmpty()
            item {
                Text(
                    text = if (granted) PERMISSIONS_OK else PERMISSIONS_MISSING,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (granted) CrossbeatColors.Success else MaterialTheme.colorScheme.error,
                )
            }
            if (!granted) {
                item { Notice(EXPLANATION) }
                item {
                    Chip(
                        label = if (status.missingForeground.isNotEmpty()) REQUEST_PERMISSIONS else REQUEST_BACKGROUND,
                        onClick = {
                            askedOnce = true
                            if (status.missingForeground.isNotEmpty()) {
                                foregroundLauncher.launch(status.missingForeground.toTypedArray())
                            } else {
                                backgroundLauncher.launch(status.missingBackground.toTypedArray())
                            }
                        },
                        style = ChipStyle.Primary,
                        centered = true,
                    )
                }
                if (askedOnce) item { Notice(PERMISSIONS_DENIED_HINT) }
            }

            item { LabeledValue(QUEUE_LABEL, status.queueSize.toString()) }
            item { LabeledValue(LAST_ACK_LABEL, formatEpoch(status.lastAckMs, NEVER)) }
            item { LabeledValue(BRIDGE_LABEL, formatEpoch(status.lastBridgeMs, NOTHING_RECEIVED)) }

            if (status.queueSize > 0) {
                item {
                    Chip(
                        label = SYNC_NOW,
                        onClick = {
                            HealthModule.syncNow(context)
                            refresh++
                        },
                        icon = R.drawable.ic_menu_health,
                        iconTint = CrossbeatColors.Orange,
                    )
                }
            }
        }
    }
}
