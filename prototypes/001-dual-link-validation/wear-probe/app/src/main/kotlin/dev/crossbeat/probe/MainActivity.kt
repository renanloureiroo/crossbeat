package dev.crossbeat.probe

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.crossbeat.probe.link.LinkSnapshot
import dev.crossbeat.probe.log.EventLog
import dev.crossbeat.probe.log.Session
import dev.crossbeat.probe.log.SessionConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The single watch screen: link state and since when (FR-003), session, form and strategy
 * (FR-004), Android phone, markers for provoked interruptions, and the last events.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (forwardRemote(intent)) {
            finish()
            return
        }
        setContent { MaterialTheme { ProbeScreen() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        forwardRemote(intent)
    }

    /**
     * Commands from the Mac, so the developer does not tap through each step:
     * `adb shell am start -n dev.crossbeat.probe/.MainActivity --es cb SESSION_START --es kind exploratory ...`.
     * `cb` is the suffix of a [LinkService] action; every other string or int extra is passed through.
     */
    private fun forwardRemote(intent: Intent?): Boolean {
        val action = intent?.getStringExtra("cb") ?: return false
        val extras = intent.extras ?: return false
        LinkService.send(this, "dev.crossbeat.probe.$action") {
            for (key in extras.keySet()) {
                if (key == "cb") continue
                @Suppress("DEPRECATION")
                when (val v = extras.get(key)) {
                    is String -> putExtra(key, v)
                    is Int -> putExtra(key, v)
                }
            }
        }
        return true
    }
}

private val PERMISSIONS = arrayOf(
    Manifest.permission.BLUETOOTH_CONNECT,
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_ADVERTISE,
    Manifest.permission.POST_NOTIFICATIONS,
)

private val INTERRUPTIONS = listOf("out-of-range", "bt-toggle-iphone", "bt-toggle-watch", "watch-reboot")
private val FREE_MARKERS = listOf("obs", "android-bt-off", "android-bt-on", "android-check")

private fun hasPermissions(context: Context) = PERMISSIONS.all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

private fun <T> List<T>.next(current: T): T = this[(indexOf(current) + 1) % size]

private fun hhmmss(ms: Long) = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(ms))

@SuppressLint("BatteryLife")
private fun requestBatteryExemptionOnce(context: Context) {
    val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val power = context.getSystemService(PowerManager::class.java)
    if (prefs.getBoolean("batteryAsked", false) || power.isIgnoringBatteryOptimizations(context.packageName)) return
    prefs.edit().putBoolean("batteryAsked", true).apply()
    context.startActivity(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
    )
}

@Composable
private fun ProbeScreen() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasPermissions(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasPermissions(context)
    }
    LaunchedEffect(granted) {
        if (granted) {
            LinkService.send(context, LinkService.ACTION_START) { putExtra(LinkService.EXTRA_CAUSE, "ui") }
            requestBatteryExemptionOnce(context)
        }
    }

    val link by ProbeState.link.collectAsState()
    val companion by ProbeState.companion.collectAsState()
    val session by Session.current.collectAsState()
    val recent by EventLog.recent.collectAsState()
    var pickingPhone by remember { mutableStateOf(false) }

    val listState = rememberScalingLazyListState()
    AppScaffold {
        ScreenScaffold(scrollState = listState) {
            ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                item { ListHeader { Text("CB Probe") } }
                if (!granted) {
                    item {
                        Text(
                            "O protótipo usa o Bluetooth para falar com o iPhone e uma notificação fixa para seguir rodando com a tela apagada.",
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                    item { Button(onClick = { launcher.launch(PERMISSIONS) }) { Text("Conceder permissões") } }
                    return@ScalingLazyColumn
                }
                linkItems(link)
                linkButtons(context, session)
                item { ListHeader { Text("Android") } }
                item { Text("Link: $companion", fontSize = 12.sp) }
                item {
                    FilledTonalButton(onClick = { pickingPhone = !pickingPhone }) {
                        Text(if (pickingPhone) "Fechar lista" else "Escolher celular")
                    }
                }
                if (pickingPhone) phoneItems(context) { pickingPhone = false }
                sessionItems(context, session)
                markerItems(context)
                item { ListHeader { Text("Eventos") } }
                items(recent) { line -> Text(line, fontSize = 10.sp) }
            }
        }
    }
}

private fun ScalingLazyListScope.linkItems(link: LinkSnapshot) {
    item { ListHeader { Text("Link com o iPhone") } }
    item {
        Text(
            "${link.state.wire} desde ${hhmmss(link.since)}\nforma ${link.topology} · ${link.strategy} · ${link.role?.wire ?: "-"}",
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
}

private fun ScalingLazyListScope.linkButtons(context: Context, session: SessionConfig?) {
    fun strategyFor(topology: String) =
        if (session?.topology == topology) session.strategy else SessionConfig.strategiesFor(topology).first()
    item {
        Button(onClick = {
            LinkService.send(context, LinkService.ACTION_LINK_START) {
                putExtra(LinkService.EXTRA_TOPOLOGY, "A")
                putExtra(LinkService.EXTRA_STRATEGY, strategyFor("A"))
            }
        }) { Text("Anunciar (forma A)") }
    }
    item {
        Button(onClick = {
            LinkService.send(context, LinkService.ACTION_LINK_START) {
                putExtra(LinkService.EXTRA_TOPOLOGY, "B")
                putExtra(LinkService.EXTRA_STRATEGY, strategyFor("B"))
            }
        }) { Text("Conectar (forma B)") }
    }
    item {
        FilledTonalButton(onClick = { LinkService.send(context, LinkService.ACTION_LINK_STOP) }) { Text("Parar link") }
    }
}

@SuppressLint("MissingPermission")
private fun ScalingLazyListScope.phoneItems(context: Context, onPicked: () -> Unit) {
    val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    val bonded = adapter?.bondedDevices?.toList().orEmpty()
    // Stored only on the watch; the screen shows the name and the last 5 address characters.
    items(bonded) { device ->
        FilledTonalButton(onClick = {
            LinkService.send(context, LinkService.ACTION_SET_COMPANION) {
                putExtra(LinkService.EXTRA_ADDRESS, device.address)
            }
            onPicked()
        }) { Text("${device.name ?: "?"} …${device.address.takeLast(5)}", fontSize = 11.sp) }
    }
}

private fun ScalingLazyListScope.sessionItems(context: Context, session: SessionConfig?) {
    item { ListHeader { Text("Sessão") } }
    if (session != null) {
        item {
            Text(
                "${session.sessionId}\n${session.kind} · ${session.topology} · ${session.strategy}\niPhone: ${session.iosAppRole} · ${session.iosAppState}",
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )
        }
        item {
            FilledTonalButton(onClick = { LinkService.send(context, LinkService.ACTION_SESSION_END) }) {
                Text("Encerrar sessão")
            }
        }
        return
    }
    item { SessionForm(context) }
}

@Composable
private fun SessionForm(context: Context) {
    var kind by remember { mutableStateOf("exploratory") }
    var topology by remember { mutableStateOf("B") }
    var strategy by remember { mutableStateOf("b-autoconnect") }
    var iosRole by remember { mutableStateOf("link-peripheral") }
    var iosState by remember { mutableStateOf("foreground") }

    // `control` has no link with the iPhone (data-model.md → Sessão de teste).
    val isControl = kind == "control"
    val topo = if (isControl) "none" else topology
    val strat = if (isControl) "none" else strategy
    val role = if (isControl) "none" else iosRole

    androidx.compose.foundation.layout.Column {
        FilledTonalButton(onClick = {
            kind = SessionConfig.KINDS.next(kind)
        }) { Text("Tipo: $kind", fontSize = 11.sp) }
        if (!isControl) {
            FilledTonalButton(onClick = {
                topology = listOf("A", "B").next(topology)
                strategy = SessionConfig.strategiesFor(topology).first()
                iosRole = if (topology == "A") "link-central" else "link-peripheral"
            }) { Text("Forma: $topology", fontSize = 11.sp) }
            FilledTonalButton(onClick = {
                strategy = SessionConfig.strategiesFor(topology).next(strategy)
            }) { Text("Estratégia: $strategy", fontSize = 11.sp) }
            FilledTonalButton(onClick = {
                iosRole = SessionConfig.IOS_ROLES.filter { it != "none" }.next(iosRole)
            }) { Text("iPhone: $iosRole", fontSize = 11.sp) }
        }
        FilledTonalButton(onClick = {
            iosState = SessionConfig.IOS_STATES.next(iosState)
        }) { Text("Estado iPhone: $iosState", fontSize = 11.sp) }
        Button(onClick = {
            LinkService.send(context, LinkService.ACTION_SESSION_START) {
                putExtra(LinkService.EXTRA_KIND, kind)
                putExtra(LinkService.EXTRA_TOPOLOGY, topo)
                putExtra(LinkService.EXTRA_STRATEGY, strat)
                putExtra(LinkService.EXTRA_IOS_ROLE, role)
                putExtra(LinkService.EXTRA_IOS_STATE, iosState)
            }
        }) { Text("Iniciar sessão") }
    }
}

private fun ScalingLazyListScope.markerItems(context: Context) {
    item { ListHeader { Text("Marcações") } }
    item { MarkerForm(context) }
}

/**
 * Two marks per provoked interruption (data-model.md → Tentativa de interrupção):
 * `start` before provoking it and `restored` when the cause is undone. For
 * `watch-reboot` only `start`: the service's own `boot` event is the second mark.
 */
@Composable
private fun MarkerForm(context: Context) {
    var kind by remember { mutableStateOf(INTERRUPTIONS.first()) }
    var trial by remember { mutableIntStateOf(1) }
    var free by remember { mutableStateOf(FREE_MARKERS.first()) }

    fun mark(phase: String) = LinkService.send(context, LinkService.ACTION_MARKER) {
        putExtra(LinkService.EXTRA_LABEL, "$kind #$trial $phase")
        putExtra(LinkService.EXTRA_KIND, kind)
        putExtra(LinkService.EXTRA_TRIAL, trial)
        putExtra(LinkService.EXTRA_PHASE, phase)
    }

    androidx.compose.foundation.layout.Column {
        FilledTonalButton(onClick = { kind = INTERRUPTIONS.next(kind) }) { Text("Interrupção: $kind", fontSize = 11.sp) }
        FilledTonalButton(onClick = { trial = if (trial >= 9) 1 else trial + 1 }) { Text("Tentativa: $trial", fontSize = 11.sp) }
        Button(onClick = { mark("start") }) { Text("Marcar início") }
        if (kind != "watch-reboot") {
            Button(onClick = {
                mark("restored")
                trial = if (trial >= 9) 1 else trial + 1
            }) { Text("Marcar restaurado") }
        }
        FilledTonalButton(onClick = { free = FREE_MARKERS.next(free) }) { Text("Livre: $free", fontSize = 11.sp) }
        Button(onClick = {
            LinkService.send(context, LinkService.ACTION_MARKER) { putExtra(LinkService.EXTRA_LABEL, free) }
        }) { Text("Marcar livre") }
    }
}
