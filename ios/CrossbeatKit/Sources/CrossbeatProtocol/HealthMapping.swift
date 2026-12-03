import Foundation

/// How a `HealthType` is stored in HealthKit, as plain strings so it can be tested without
/// HealthKit. The identifiers are the raw values of `HKQuantityTypeIdentifier` /
/// `HKCategoryTypeIdentifier`, and the units are `HKUnit(from:)` strings (docs/saude.md).
public enum HealthKitSampleKind: Sendable, Equatable {
    case quantity(identifier: String, unit: String)
    case category(identifier: String)
}

/// A value of `HKCategoryValueSleepAnalysis`.
public struct SleepAnalysisValue: Sendable, Equatable {
    public let name: String
    public let rawValue: Int
}

/// A value of `HKWorkoutActivityType`.
public struct WorkoutActivity: Sendable, Equatable {
    public let name: String
    public let rawValue: UInt
}

public enum HealthMapping {
    public static let heartRateIdentifier = "HKQuantityTypeIdentifierHeartRate"
    public static let stepCountIdentifier = "HKQuantityTypeIdentifierStepCount"
    public static let activeEnergyIdentifier = "HKQuantityTypeIdentifierActiveEnergyBurned"
    public static let distanceWalkingRunningIdentifier = "HKQuantityTypeIdentifierDistanceWalkingRunning"
    public static let distanceCyclingIdentifier = "HKQuantityTypeIdentifierDistanceCycling"
    public static let distanceSwimmingIdentifier = "HKQuantityTypeIdentifierDistanceSwimming"
    public static let flightsClimbedIdentifier = "HKQuantityTypeIdentifierFlightsClimbed"
    public static let oxygenSaturationIdentifier = "HKQuantityTypeIdentifierOxygenSaturation"
    public static let sleepAnalysisIdentifier = "HKCategoryTypeIdentifierSleepAnalysis"

    public static let energyUnit = "kcal"
    public static let distanceUnit = "m"

    /// Every quantity type identifier the app writes (samples and workout totals).
    public static let writtenQuantityIdentifiers: [String] = [
        heartRateIdentifier, stepCountIdentifier, activeEnergyIdentifier, distanceWalkingRunningIdentifier,
        distanceCyclingIdentifier, distanceSwimmingIdentifier, flightsClimbedIdentifier, oxygenSaturationIdentifier,
    ]

    /// `nil` for unspecified or unknown types, which are not written.
    public static func kind(for type: HealthType) -> HealthKitSampleKind? {
        switch type {
        case .heartRate: .quantity(identifier: heartRateIdentifier, unit: "count/min")
        case .steps: .quantity(identifier: stepCountIdentifier, unit: "count")
        case .activeCalories: .quantity(identifier: activeEnergyIdentifier, unit: energyUnit)
        case .distance: .quantity(identifier: distanceWalkingRunningIdentifier, unit: distanceUnit)
        case .floors: .quantity(identifier: flightsClimbedIdentifier, unit: "count")
        case .spo2: .quantity(identifier: oxygenSaturationIdentifier, unit: "%")  // fraction 0...1
        case .sleepStage: .category(identifier: sleepAnalysisIdentifier)
        case .unspecified, .unrecognized: nil
        }
    }

    /// The HealthKit type identifier a sample of this type is written to.
    public static func identifier(for type: HealthType) -> String? {
        switch kind(for: type) {
        case .quantity(let identifier, _): identifier
        case .category(let identifier): identifier
        case nil: nil
        }
    }

    public static func sleepValue(for stage: SleepStage) -> SleepAnalysisValue? {
        switch stage {
        case .unspecified: SleepAnalysisValue(name: "asleepUnspecified", rawValue: 1)
        case .awake: SleepAnalysisValue(name: "awake", rawValue: 2)
        case .light: SleepAnalysisValue(name: "asleepCore", rawValue: 3)
        case .deep: SleepAnalysisValue(name: "asleepDeep", rawValue: 4)
        case .rem: SleepAnalysisValue(name: "asleepREM", rawValue: 5)
        case .unrecognized: nil
        }
    }

    /// The sleep stage carried in `HealthSample.value`, or `nil` when it is not a whole number.
    public static func sleepStage(fromValue value: Double) -> SleepStage? {
        guard value.isFinite, value.rounded() == value, value >= 0, value <= Double(Int32.max) else { return nil }
        return SleepStage(rawValue: Int32(value))
    }

    public static func workoutActivity(for type: WorkoutType) -> WorkoutActivity {
        switch type {
        case .walking: WorkoutActivity(name: "walking", rawValue: 52)
        case .running: WorkoutActivity(name: "running", rawValue: 37)
        case .cycling: WorkoutActivity(name: "cycling", rawValue: 13)
        case .swimming: WorkoutActivity(name: "swimming", rawValue: 46)
        case .strength: WorkoutActivity(name: "traditionalStrengthTraining", rawValue: 50)
        case .yoga: WorkoutActivity(name: "yoga", rawValue: 57)
        case .hiking: WorkoutActivity(name: "hiking", rawValue: 24)
        case .elliptical: WorkoutActivity(name: "elliptical", rawValue: 16)
        case .rowing: WorkoutActivity(name: "rowing", rawValue: 35)
        case .unspecified, .unrecognized: WorkoutActivity(name: "other", rawValue: 3000)
        }
    }

    /// The distance type that goes with a workout. `nil` when HealthKit (iOS 17) has no
    /// matching distance type; the distance of that workout is then not written.
    public static func workoutDistanceIdentifier(for type: WorkoutType) -> String? {
        switch type {
        case .walking, .running, .hiking: distanceWalkingRunningIdentifier
        case .cycling: distanceCyclingIdentifier
        case .swimming: distanceSwimmingIdentifier
        default: nil
        }
    }
}

// MARK: - Source preference

/// Which source the app writes for the types both the watch and Samsung Health provide.
public enum PreferredSource: String, Codable, Sendable, CaseIterable {
    case watch
    case samsungHealth
}

/// Per-type source choice (spec 003, US3). Default: the watch for steps and distance, and
/// Samsung Health for active calories, which the watch does not send: Health Services only
/// reports calories with the basal energy included (spec 006, US2).
public struct SourceSelection: Codable, Sendable, Equatable {
    public var steps: PreferredSource
    public var activeCalories: PreferredSource
    public var distance: PreferredSource

    public init(steps: PreferredSource = .watch, activeCalories: PreferredSource = .samsungHealth, distance: PreferredSource = .watch) {
        self.steps = steps
        self.activeCalories = activeCalories
        self.distance = distance
    }

    /// The preferred source of a type, or `nil` when the type has no choice.
    public func preferred(for type: HealthType) -> PreferredSource? {
        switch type {
        case .steps: steps
        case .activeCalories: activeCalories
        case .distance: distance
        default: nil
        }
    }

    /// Whether a sample of this type and source is written. A sample without a source counts
    /// as coming from the watch, the only sender that may leave it out.
    public func accepts(type: HealthType, source: Source) -> Bool {
        guard let preferred = preferred(for: type) else { return true }
        switch source {
        case .samsungHealth: return preferred == .samsungHealth
        case .watchHealthServices, .unspecified: return preferred == .watch
        case .unrecognized: return false
        }
    }
}

// MARK: - Batch planning

/// Why an item of a `HealthBatch` is not written (it is still acknowledged).
public enum HealthSkipReason: Sendable, Equatable {
    case invalid
    case sourcePreference
}

/// Splits a `HealthBatch` into what to write and what to acknowledge without writing.
public struct HealthBatchPlan: Sendable, Equatable {
    public var samples: [HealthSample] = []
    public var workouts: [Workout] = []
    public var skipped: [SkippedItem] = []

    public struct SkippedItem: Sendable, Equatable {
        public let syncId: String
        public let reason: HealthSkipReason
    }

    public init(batch: HealthBatch, selection: SourceSelection) {
        for sample in batch.samples {
            if !Self.isValid(sample) {
                skipped.append(SkippedItem(syncId: sample.syncId, reason: .invalid))
            } else if !selection.accepts(type: sample.type, source: sample.source) {
                skipped.append(SkippedItem(syncId: sample.syncId, reason: .sourcePreference))
            } else {
                samples.append(sample)
            }
        }
        for workout in batch.workouts {
            if Self.isValid(workout) {
                workouts.append(workout)
            } else {
                skipped.append(SkippedItem(syncId: workout.syncId, reason: .invalid))
            }
        }
    }

    /// Samples with an unknown type, `end < start`, a negative or non-finite value, an SpO2
    /// outside 0...1 or an unknown sleep stage are not written (spec 003, edge cases).
    public static func isValid(_ sample: HealthSample) -> Bool {
        guard !sample.syncId.isEmpty, HealthMapping.kind(for: sample.type) != nil else { return false }
        guard sample.endEpochMs >= sample.startEpochMs, sample.value.isFinite, sample.value >= 0 else { return false }
        switch sample.type {
        case .spo2:
            return sample.value <= 1
        case .sleepStage:
            guard let stage = HealthMapping.sleepStage(fromValue: sample.value) else { return false }
            return HealthMapping.sleepValue(for: stage) != nil
        default:
            return true
        }
    }

    public static func isValid(_ workout: Workout) -> Bool {
        !workout.syncId.isEmpty && workout.endEpochMs > workout.startEpochMs
            && workout.activeCaloriesKcal.isFinite && workout.activeCaloriesKcal >= 0
            && workout.distanceM.isFinite && workout.distanceM >= 0
    }
}

extension Date {
    /// A `Date` from Unix epoch milliseconds, the time format of the protocol.
    public init(epochMilliseconds: Int64) {
        self.init(timeIntervalSince1970: Double(epochMilliseconds) / 1000)
    }
}
