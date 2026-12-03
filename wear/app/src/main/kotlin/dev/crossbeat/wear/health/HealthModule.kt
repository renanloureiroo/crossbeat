package dev.crossbeat.wear.health

import android.content.Context
import android.util.Log
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.PassiveListenerConfig
import dev.crossbeat.protocol.v1.HealthSample
import dev.crossbeat.wear.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.days

internal const val TAG = "Crossbeat"

// Counts and ids only: health values are never logged.
internal fun logI(message: String) {
    Log.i(TAG, message)
}

internal fun logW(message: String) {
    Log.w(TAG, message)
}

/** Whether Health Services can be used on this watch. */
enum class HealthServicesAvailability { UNKNOWN, AVAILABLE, UNAVAILABLE }

/**
 * Entry point of the health feature (specs 003 and 004). [start] is called from
 * `Application.onCreate`, again after the user grants permissions, and from [HealthBootReceiver].
 * It is idempotent and never throws.
 */
object HealthModule {
    private val RETENTION_MS = 30.days.inWholeMilliseconds

    private val _availability = MutableStateFlow(HealthServicesAvailability.UNKNOWN)
    val availability: StateFlow<HealthServicesAvailability> = _availability

    /** Data types currently registered with the passive listener (empty: none). */
    private val _registeredTypes = MutableStateFlow<Set<DataType<*, *>>>(emptySet())
    val registeredTypes: StateFlow<Set<DataType<*, *>>> = _registeredTypes

    @Volatile private var queueInstance: HealthQueueStore? = null
    @Volatile private var engine: HealthSyncEngine? = null
    private val registration = Mutex()

    fun queue(context: Context): HealthQueueStore =
        queueInstance ?: synchronized(this) {
            queueInstance ?: SqliteHealthQueue(context.applicationContext).also { queueInstance = it }
        }

    fun start(context: Context) {
        try {
            ensureEngine(context)
        } catch (e: Exception) {
            logW("health sync engine not started: ${e.javaClass.simpleName}")
        }
        registerPassive(context, force = false)
    }

    /**
     * Registers the passive listener for the supported and permitted types. With [force] false it
     * skips the call when the same types are already registered by this process.
     */
    fun registerPassive(context: Context, force: Boolean): Job {
        val appContext = context.applicationContext
        return AppGraph.scope.launch {
            registration.withLock {
                try {
                    doRegister(appContext, force)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _availability.value = HealthServicesAvailability.UNAVAILABLE
                    logW("health services unavailable: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    private suspend fun doRegister(context: Context, force: Boolean) {
        val client = HealthServices.getClient(context).passiveMonitoringClient
        val supported = client.getCapabilitiesAsync().await().supportedDataTypesPassiveMonitoring
        _availability.value = HealthServicesAvailability.AVAILABLE

        val wanted = PassiveMapper.dataTypes.keys.filter { type ->
            type in supported && when (type) {
                DataType.HEART_RATE_BPM -> HealthPermissions.canReadHeartRate(context)
                else -> HealthPermissions.canReadActivity(context)
            }
        }.toSet()

        if (!force && wanted == _registeredTypes.value) return
        if (wanted.isEmpty()) {
            if (_registeredTypes.value.isNotEmpty() || force) {
                client.clearPassiveListenerServiceAsync().await()
            }
            _registeredTypes.value = emptySet()
            logI("passive health monitoring off (no permitted types)")
            return
        }
        val config = PassiveListenerConfig.builder().setDataTypes(wanted).build()
        client.setPassiveListenerServiceAsync(HealthPassiveService::class.java, config).await()
        _registeredTypes.value = wanted
        logI("passive health monitoring registered: ${wanted.size} types")
    }

    /** Queues samples from Health Services (blocking; call off the main thread when possible). */
    fun enqueueSamples(context: Context, samples: List<HealthSample>): List<String> {
        if (samples.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        return enqueue(context, samples.map { QueueItem.of(it, now) })
    }

    /** Upserts [items], drops what is older than 30 days and nudges the engine. Blocking. */
    fun enqueue(context: Context, items: List<QueueItem>): List<String> {
        val q = queue(context)
        val stored = q.upsert(items)
        q.pruneEndedBefore(System.currentTimeMillis() - RETENTION_MS)
        notifyNewItems(context)
        return stored
    }

    fun notifyNewItems(context: Context) {
        try {
            ensureEngine(context).notifyNewItems()
        } catch (e: Exception) {
            logW("health sync engine not available: ${e.javaClass.simpleName}")
        }
    }

    /** Sends the queue now (used by the health screen). */
    fun syncNow(context: Context) {
        try {
            ensureEngine(context).syncNow()
        } catch (e: Exception) {
            logW("health sync engine not available: ${e.javaClass.simpleName}")
        }
    }

    private fun ensureEngine(context: Context): HealthSyncEngine {
        engine?.let { return it }
        return synchronized(this) {
            engine ?: HealthSyncEngine(
                queue = queue(context),
                channel = AppGraph.channel,
                scope = AppGraph.scope,
            ).also {
                it.start()
                engine = it
            }
        }
    }
}
