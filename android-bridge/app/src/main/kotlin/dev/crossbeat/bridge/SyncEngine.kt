package dev.crossbeat.bridge

import dev.crossbeat.bridge.model.ActiveCaloriesRecord
import dev.crossbeat.bridge.model.HealthKind
import dev.crossbeat.bridge.model.HealthRecord
import dev.crossbeat.bridge.model.SleepStageRecord
import dev.crossbeat.bridge.model.Spo2Record
import dev.crossbeat.bridge.model.WorkoutRecord
import dev.crossbeat.protocol.v1.HealthSample
import dev.crossbeat.protocol.v1.Workout
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One sync pass: for each kind, read from Samsung Health since the watermark (minus the re-read
 * margin), map, send to the watch, and advance the watermark only when everything was acked.
 * Kinds are independent: a failure in one does not stop the others.
 *
 * Active calories follow the closed-hour rule of [WatermarkPolicy]: no re-read margin, hours
 * without energy are not sent and do not move the watermark.
 */
class SyncEngine(
    private val source: SamsungHealthSource,
    private val sender: WatchSender,
    private val state: BridgeStateStore,
    private val clock: Clock = Clock.systemUTC(),
    /** Zone whose clock hours bound the active calories buckets. */
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {

    // The periodic and the on-demand workers may overlap; watermarks must not race.
    private val mutex = Mutex()

    suspend fun run(): Map<HealthKind, SyncStatus> = mutex.withLock { runLocked() }

    private suspend fun runLocked(): Map<HealthKind, SyncStatus> {
        val now = clock.instant()
        if (source.status() != SdkStatus.AVAILABLE) {
            return HealthKind.entries.associateWith { kind ->
                record(kind, SyncStatus.SDK_UNAVAILABLE, read = 0, acked = 0)
            }
        }
        val granted = source.grantedKinds()
        return HealthKind.entries.associateWith { kind ->
            if (kind !in granted) record(kind, SyncStatus.NO_PERMISSION, 0, 0) else syncKind(kind, now)
        }
    }

    private suspend fun syncKind(kind: HealthKind, now: Instant): SyncStatus {
        val watermark = state.watermark(kind) ?: WatermarkPolicy.initial(now)
        val from = when (kind) {
            HealthKind.ACTIVE_CALORIES -> WatermarkPolicy.readFromHour(watermark, zone())
            else -> WatermarkPolicy.readFrom(watermark)
        }

        val read: List<HealthRecord> = try {
            when (kind) {
                HealthKind.SLEEP -> source.readSleep(from, now)
                HealthKind.SPO2 -> source.readSpo2(from, now)
                HealthKind.WORKOUT -> source.readWorkouts(from, now)
                // The source already returns closed hours only; filtering again keeps the rule
                // in one tested place.
                HealthKind.ACTIVE_CALORIES ->
                    WatermarkPolicy.closedHours(source.readActiveCalories(from, now), now)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return record(kind, SyncStatus.READ_FAILED, 0, 0)
        }

        // Records that turn into an item to send. Hours without active energy are dropped by the
        // mapper and, like everything else that is not sent, do not move the watermark.
        val records = mutableListOf<HealthRecord>()
        val samples = mutableListOf<HealthSample>()
        val workouts = mutableListOf<Workout>()
        for (r in read) {
            when (r) {
                is SleepStageRecord -> samples += HealthMapper.toSample(r)
                is Spo2Record -> samples += HealthMapper.toSample(r)
                is WorkoutRecord -> workouts += HealthMapper.toWorkout(r)
                is ActiveCaloriesRecord -> samples += HealthMapper.toSampleOrNull(r) ?: continue
            }
            records += r
        }

        if (records.isEmpty()) {
            // Persist the first-run watermark so the 7-day window is anchored to the first run.
            if (state.watermark(kind) == null) state.setWatermark(kind, watermark)
            return record(kind, SyncStatus.NOTHING_NEW, 0, 0)
        }
        // Items with the same sync_id (e.g. two sessions starting at the same ms) would make the
        // ack ambiguous; keep the newest version only.
        val uniqueSamples = samples.groupBy { it.sync_id }.values.map { g -> g.maxBy { it.sync_version } }
        val uniqueWorkouts = workouts.groupBy { it.sync_id }.values.map { g -> g.maxBy { it.sync_version } }

        val result = sender.send(uniqueSamples, uniqueWorkouts)
        val next = WatermarkPolicy.advance(
            current = watermark,
            readEnds = records.map { it.end },
            sentIds = result.sentIds,
            ackedIds = result.ackedIds,
        )
        if (result.allAcked) state.setWatermark(kind, next)

        val status = when (result.failure) {
            SendResult.Failure.WATCH_UNREACHABLE -> SyncStatus.WATCH_UNREACHABLE
            SendResult.Failure.ACK_TIMEOUT -> SyncStatus.ACK_TIMEOUT
            SendResult.Failure.SEND_FAILED -> SyncStatus.SEND_FAILED
            null -> if (result.allAcked) SyncStatus.OK else SyncStatus.PARTIAL_ACK
        }
        return record(kind, status, records.size, result.ackedIds.size)
    }

    private suspend fun record(kind: HealthKind, status: SyncStatus, read: Int, acked: Int): SyncStatus {
        state.setLastRun(kind, LastRun(clock.instant(), status, read, acked))
        return status
    }
}
