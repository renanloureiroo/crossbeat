import CrossbeatProtocol
import Foundation
import HealthKit
import os

/// Writes `HealthBatch` items to HealthKit (specs 003 and 004) and returns the ids to put in the
/// `HealthAck`. Every object carries `HKMetadataKeySyncIdentifier` = `sync_id` and
/// `HKMetadataKeySyncVersion` = `sync_version`, so a resent item replaces (or is ignored by)
/// the one already stored instead of duplicating it.
///
/// Acknowledged: saved items; items skipped by source preference; invalid items; items of a type
/// whose sharing the user denied; items HealthKit refuses as duplicates. Not acknowledged (the
/// watch sends them again): items of a type not asked yet and items that failed to save.
@MainActor
@Observable
final class HealthWriter {
    /// A type shown in the permissions list.
    struct Kind: Identifiable, Hashable {
        let id: String
        let label: String
        let objectType: HKObjectType
    }

    let isAvailable: Bool
    let preferences: SourcePreferences
    let history: SyncHistory
    private(set) var statuses: [String: HKAuthorizationStatus] = [:]
    private(set) var isProcessing = false
    private(set) var lastError: String?

    /// Created on first use.
    @ObservationIgnored private lazy var store = HKHealthStore()
    @ObservationIgnored private var tail: Task<Void, Never>?
    @ObservationIgnored private let log = Logger(subsystem: AppIdentifier.bundle, category: "health")

    init(preferences: SourcePreferences, history: SyncHistory) {
        self.preferences = preferences
        self.history = history
        #if DEBUG
        if DemoMode.isActive {
            // Demo mode: every type authorized, without asking HealthKit.
            isAvailable = true
            statuses = Dictionary(uniqueKeysWithValues: Self.kinds.map { ($0.id, HKAuthorizationStatus.sharingAuthorized) })
            return
        }
        #endif
        isAvailable = HKHealthStore.isHealthDataAvailable()
        refreshStatuses()
    }

    // MARK: Types

    static let kinds: [Kind] = [
        quantityKind(.heartRate, "Frequência cardíaca"),
        quantityKind(.stepCount, "Passos"),
        quantityKind(.activeEnergyBurned, "Calorias ativas"),
        quantityKind(.distanceWalkingRunning, "Distância (caminhada e corrida)"),
        quantityKind(.distanceCycling, "Distância (ciclismo)"),
        quantityKind(.distanceSwimming, "Distância (natação)"),
        quantityKind(.flightsClimbed, "Andares"),
        quantityKind(.oxygenSaturation, "Oxigênio no sangue"),
        Kind(id: HealthMapping.sleepAnalysisIdentifier, label: "Sono", objectType: HKCategoryType(.sleepAnalysis)),
        Kind(id: "HKWorkoutTypeIdentifier", label: "Treinos", objectType: HKObjectType.workoutType()),
    ]

    private static func quantityKind(_ identifier: HKQuantityTypeIdentifier, _ label: String) -> Kind {
        Kind(id: identifier.rawValue, label: label, objectType: HKQuantityType(identifier))
    }

    private static var shareTypes: Set<HKSampleType> {
        Set(kinds.compactMap { $0.objectType as? HKSampleType })
    }

    static func label(for type: HealthType) -> String {
        switch type {
        case .heartRate: "Frequência cardíaca"
        case .steps: "Passos"
        case .activeCalories: "Calorias ativas"
        case .distance: "Distância"
        case .floors: "Andares"
        case .sleepStage: "Sono"
        case .spo2: "Oxigênio no sangue"
        case .unspecified, .unrecognized: "Outro"
        }
    }

    // MARK: Authorization

    var needsAuthorization: Bool {
        isAvailable && statuses.values.contains(.notDetermined)
    }

    func refreshStatuses() {
        #if DEBUG
        if DemoMode.isActive { return }
        #endif
        guard isAvailable else { return }
        var result: [String: HKAuthorizationStatus] = [:]
        for kind in Self.kinds { result[kind.id] = store.authorizationStatus(for: kind.objectType) }
        statuses = result
    }

    /// Asks for write access to every type (iOS shows the sheet only for types not asked yet).
    func requestAuthorization() async {
        #if DEBUG
        if DemoMode.isActive { return }
        #endif
        guard isAvailable else { return }
        do {
            try await store.requestAuthorization(toShare: Self.shareTypes, read: [])
            lastError = nil
        } catch {
            lastError = error.localizedDescription
        }
        refreshStatuses()
    }

    // MARK: Writing

    /// Writes batches one at a time, in arrival order, and calls `completion` with the ids to ack.
    func enqueue(_ batch: HealthBatch, completion: @escaping @MainActor ([String]) -> Void) {
        #if DEBUG
        if DemoMode.isActive { return }  // the demo never writes to HealthKit
        #endif
        let previous = tail
        tail = Task { @MainActor [weak self] in
            await previous?.value
            guard let self else { return }
            let acked = await self.write(batch)
            completion(acked)
        }
    }

    private func write(_ batch: HealthBatch) async -> [String] {
        isProcessing = true
        defer { isProcessing = false }
        refreshStatuses()

        let plan = HealthBatchPlan(batch: batch, selection: preferences.selection)
        var entry = SyncHistory.Entry(date: Date())
        var acked = plan.skipped.map(\.syncId)
        entry.skippedByPreference = plan.skipped.filter { $0.reason == .sourcePreference }.count
        entry.invalid = plan.skipped.filter { $0.reason == .invalid }.count

        guard isAvailable else {
            entry.failed = plan.samples.count + plan.workouts.count
            entry.error = "O app Saúde não está disponível neste aparelho."
            history.record(entry)
            return acked
        }

        // Samples: one save call for the whole batch.
        var objects: [(id: String, label: String, object: HKObject)] = []
        for sample in plan.samples {
            guard let (type, object) = Self.makeObject(sample) else {
                acked.append(sample.syncId)
                entry.invalid += 1
                continue
            }
            switch store.authorizationStatus(for: type) {
            case .sharingAuthorized:
                objects.append((sample.syncId, Self.label(for: sample.type), object))
            case .sharingDenied:
                acked.append(sample.syncId)
                entry.denied += 1
            default:
                entry.waitingAuthorization += 1
            }
        }
        if !objects.isEmpty {
            if store.authorizationStatus(for: HKCategoryType(.sleepAnalysis)) == .sharingAuthorized {
                await deleteReprocessedSleep(replacedBy: plan.samples, entry: &entry)
            }
            do {
                try await store.save(objects.map(\.object))
                for item in objects {
                    acked.append(item.id)
                    entry.saved[item.label, default: 0] += 1
                }
            } catch {
                await saveOneByOne(objects, after: error, acked: &acked, entry: &entry)
            }
        }

        // Workouts: one HKWorkoutBuilder each.
        let workoutStatus = store.authorizationStatus(for: HKObjectType.workoutType())
        for workout in plan.workouts {
            switch workoutStatus {
            case .sharingAuthorized:
                do {
                    try await saveWorkout(workout)
                    acked.append(workout.syncId)
                    entry.saved["Treinos", default: 0] += 1
                } catch where Self.isRejection(error) {
                    acked.append(workout.syncId)
                    entry.rejected += 1
                } catch {
                    entry.failed += 1
                    entry.error = error.localizedDescription
                }
            case .sharingDenied:
                acked.append(workout.syncId)
                entry.denied += 1
            default:
                entry.waitingAuthorization += 1
            }
        }

        if entry.failed > 0 { log.error("health batch: \(entry.failed) item(s) failed") }
        lastError = entry.error
        history.record(entry)
        return acked
    }

    /// The batch save failed: none of it was saved. Retry each object to find the ones HealthKit
    /// refuses (acknowledged) and the ones that can still be saved.
    private func saveOneByOne(
        _ objects: [(id: String, label: String, object: HKObject)], after batchError: Error,
        acked: inout [String], entry: inout SyncHistory.Entry
    ) async {
        if let hkError = batchError as? HKError, hkError.code == .errorDatabaseInaccessible {
            // Device locked: try again with the next batch.
            entry.failed += objects.count
            entry.error = "O iPhone está bloqueado; os dados serão gravados depois."
            return
        }
        for item in objects {
            do {
                try await store.save(item.object)
                acked.append(item.id)
                entry.saved[item.label, default: 0] += 1
            } catch let error as HKError where error.code == .errorAuthorizationDenied {
                acked.append(item.id)
                entry.denied += 1
            } catch where Self.isRejection(error) {
                acked.append(item.id)
                entry.rejected += 1
            } catch {
                entry.failed += 1
                entry.error = error.localizedDescription
            }
        }
    }

    /// Deletes the sleep samples this app wrote before that a reprocessed night replaces
    /// (docs/protocolo.md, "Sono reprocessado"; the selection rule is `SleepReplacement`).
    /// A failure here does not block the save: at worst the old stages stay.
    private func deleteReprocessedSleep(replacedBy samples: [HealthSample], entry: inout SyncHistory.Entry) async {
        guard let range = SleepReplacement.queryRange(for: samples) else { return }
        let sleepType = HKCategoryType(.sleepAnalysis)
        let predicate = NSCompoundPredicate(andPredicateWithSubpredicates: [
            HKQuery.predicateForObjects(from: HKSource.default()),
            HKQuery.predicateForSamples(
                withStart: Date(epochMilliseconds: range.lowerBound),
                end: Date(epochMilliseconds: range.upperBound),
                options: []
            ),
        ])
        let descriptor = HKSampleQueryDescriptor(
            predicates: [.categorySample(type: sleepType, predicate: predicate)],
            sortDescriptors: []
        )
        do {
            let existing = try await descriptor.result(for: store)
            let stored = existing.map { sample in
                SleepReplacement.StoredSample(
                    id: sample.uuid.uuidString,
                    syncId: sample.metadata?[HKMetadataKeySyncIdentifier] as? String,
                    syncVersion: (sample.metadata?[HKMetadataKeySyncVersion] as? NSNumber)?.uint32Value,
                    startEpochMs: Int64((sample.startDate.timeIntervalSince1970 * 1000).rounded()),
                    endEpochMs: Int64((sample.endDate.timeIntervalSince1970 * 1000).rounded())
                )
            }
            let doomed = Set(SleepReplacement.samplesToDelete(stored: stored, batchSamples: samples))
            let objects = existing.filter { doomed.contains($0.uuid.uuidString) }
            guard !objects.isEmpty else { return }
            try await store.delete(objects)
            entry.replacedSleep += objects.count
        } catch {
            log.error("sleep replacement failed: \(error.localizedDescription)")
        }
    }

    /// HealthKit refuses the object itself (duplicate or invalid), so sending it again is useless.
    private static func isRejection(_ error: Error) -> Bool {
        guard let hkError = error as? HKError else { return false }
        return hkError.code == .errorInvalidArgument
    }

    private static func syncMetadata(_ syncId: String, _ version: UInt32) -> [String: Any] {
        [
            HKMetadataKeySyncIdentifier: syncId,
            HKMetadataKeySyncVersion: NSNumber(value: version),
        ]
    }

    private static func makeObject(_ sample: HealthSample) -> (HKObjectType, HKObject)? {
        let start = Date(epochMilliseconds: sample.startEpochMs)
        let end = Date(epochMilliseconds: sample.endEpochMs)
        let metadata = syncMetadata(sample.syncId, sample.syncVersion)
        switch HealthMapping.kind(for: sample.type) {
        case .quantity(let identifier, let unit):
            let type = HKQuantityType(HKQuantityTypeIdentifier(rawValue: identifier))
            let quantity = HKQuantity(unit: HKUnit(from: unit), doubleValue: sample.value)
            return (type, HKQuantitySample(type: type, quantity: quantity, start: start, end: end, metadata: metadata))
        case .category:
            guard let stage = HealthMapping.sleepStage(fromValue: sample.value),
                  let value = HealthMapping.sleepValue(for: stage)
            else { return nil }
            let type = HKCategoryType(.sleepAnalysis)
            return (type, HKCategorySample(type: type, value: value.rawValue, start: start, end: end, metadata: metadata))
        case nil:
            return nil
        }
    }

    /// Builds the workout with its energy and distance samples (FR-008 of spec 004). The associated
    /// samples carry their own sync identifiers (`<sync_id>#energy`, `<sync_id>#distance`).
    private func saveWorkout(_ workout: Workout) async throws {
        let activity = HealthMapping.workoutActivity(for: workout.type)
        let configuration = HKWorkoutConfiguration()
        configuration.activityType = HKWorkoutActivityType(rawValue: activity.rawValue) ?? .other
        if configuration.activityType == .swimming { configuration.swimmingLocationType = .unknown }

        let start = Date(epochMilliseconds: workout.startEpochMs)
        let end = Date(epochMilliseconds: workout.endEpochMs)
        var samples: [HKSample] = []
        let energyType = HKQuantityType(.activeEnergyBurned)
        if workout.activeCaloriesKcal > 0, store.authorizationStatus(for: energyType) == .sharingAuthorized {
            samples.append(HKQuantitySample(
                type: energyType,
                quantity: HKQuantity(unit: .kilocalorie(), doubleValue: workout.activeCaloriesKcal),
                start: start, end: end,
                metadata: Self.syncMetadata(workout.syncId + "#energy", workout.syncVersion)
            ))
        }
        if workout.distanceM > 0, let identifier = HealthMapping.workoutDistanceIdentifier(for: workout.type) {
            let distanceType = HKQuantityType(HKQuantityTypeIdentifier(rawValue: identifier))
            if store.authorizationStatus(for: distanceType) == .sharingAuthorized {
                samples.append(HKQuantitySample(
                    type: distanceType,
                    quantity: HKQuantity(unit: .meter(), doubleValue: workout.distanceM),
                    start: start, end: end,
                    metadata: Self.syncMetadata(workout.syncId + "#distance", workout.syncVersion)
                ))
            }
        }

        let builder = HKWorkoutBuilder(healthStore: store, configuration: configuration, device: nil)
        do {
            try await builder.beginCollection(at: start)
            if !samples.isEmpty { try await builder.addSamples(samples) }
            try await builder.addMetadata(Self.syncMetadata(workout.syncId, workout.syncVersion))
            try await builder.endCollection(at: end)
            _ = try await builder.finishWorkout()
        } catch {
            builder.discardWorkout()
            throw error
        }
    }
}

extension HKAuthorizationStatus {
    var label: String {
        switch self {
        case .sharingAuthorized: "Permitido"
        case .sharingDenied: "Negado"
        case .notDetermined: "Não solicitado"
        @unknown default: "Desconhecido"
        }
    }
}
