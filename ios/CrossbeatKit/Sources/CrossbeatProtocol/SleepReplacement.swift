import Foundation

/// Sleep reprocessing (docs/protocolo.md, "Saúde"): when Samsung Health reprocesses a night the
/// stage boundaries change and the new `sync_id`s do not match the old ones, so HealthKit cannot
/// replace them by itself. Before saving sleep stages, the app deletes the sleep samples it wrote
/// earlier that overlap a new stage, have a `sync_id` outside the batch and a lower `sync_version`
/// than that overlapping stage. This type holds that rule; the app only runs the query and delete.
public enum SleepReplacement {
    /// A sleep sample already in HealthKit, written by this app.
    public struct StoredSample: Sendable, Equatable {
        /// Opaque handle the app uses to find the HealthKit object again (its UUID string).
        public let id: String
        public let syncId: String?
        public let syncVersion: UInt32?
        public let startEpochMs: Int64
        public let endEpochMs: Int64

        public init(id: String, syncId: String?, syncVersion: UInt32?, startEpochMs: Int64, endEpochMs: Int64) {
            self.id = id
            self.syncId = syncId
            self.syncVersion = syncVersion
            self.startEpochMs = startEpochMs
            self.endEpochMs = endEpochMs
        }
    }

    /// The incoming sleep stages of a batch.
    public static func sleepStages(in samples: [HealthSample]) -> [HealthSample] {
        samples.filter { $0.type == .sleepStage }
    }

    /// Time range (epoch ms) to query: from the earliest start to the latest end of the incoming
    /// sleep stages, or `nil` when the batch has none.
    public static func queryRange(for samples: [HealthSample]) -> ClosedRange<Int64>? {
        let stages = sleepStages(in: samples)
        guard let start = stages.map(\.startEpochMs).min(), let end = stages.map(\.endEpochMs).max() else { return nil }
        return start...max(start, end)
    }

    /// Ids of the stored samples to delete before saving `batchSamples`.
    ///
    /// A stored sample is deleted when (a) it overlaps in time an incoming sleep stage, (b) its
    /// sync identifier is not one of the batch's samples and (c) its sync version is lower than
    /// that overlapping stage's. A stored sample without a sync version is kept (it cannot be
    /// compared).
    public static func samplesToDelete(stored: [StoredSample], batchSamples: [HealthSample]) -> [String] {
        let incoming = sleepStages(in: batchSamples)
        guard !incoming.isEmpty else { return [] }
        let batchIds = Set(batchSamples.map(\.syncId))
        return stored.filter { old in
            if let syncId = old.syncId, batchIds.contains(syncId) { return false }
            guard let oldVersion = old.syncVersion else { return false }
            return incoming.contains { new in
                overlaps(old.startEpochMs, old.endEpochMs, new.startEpochMs, new.endEpochMs) && oldVersion < new.syncVersion
            }
        }.map(\.id)
    }

    /// Half-open overlap; touching intervals (one ends where the other starts) do not overlap.
    static func overlaps(_ aStart: Int64, _ aEnd: Int64, _ bStart: Int64, _ bEnd: Int64) -> Bool {
        aStart < bEnd && bStart < aEnd
    }
}
