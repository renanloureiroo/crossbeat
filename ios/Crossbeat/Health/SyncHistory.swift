import Foundation

/// The last 50 health syncs (FR-008 of spec 003), kept in UserDefaults as JSON.
/// Only dates and counts are stored, never health values.
@MainActor
@Observable
final class SyncHistory {
    struct Entry: Codable, Identifiable, Equatable {
        var id = UUID()
        var date: Date
        /// Saved items per type label ("Frequência cardíaca", "Treinos"...).
        var saved: [String: Int] = [:]
        var skippedByPreference = 0
        var invalid = 0
        /// HealthKit sharing denied for the type: acknowledged without saving.
        var denied = 0
        /// HealthKit not asked yet for the type: not acknowledged, the watch sends them again.
        var waitingAuthorization = 0
        /// HealthKit refused the object (for example a sync version it already has): acknowledged.
        var rejected = 0
        /// Failed to save: not acknowledged, the watch sends them again.
        var failed = 0
        /// Old sleep stages deleted because a reprocessed night replaced them.
        var replacedSleep = 0
        var error: String?

        var savedTotal: Int { saved.values.reduce(0, +) }
        var acknowledged: Int { savedTotal + skippedByPreference + invalid + denied + rejected }
    }

    static let limit = 50
    private static let key = "health.syncHistory"

    private(set) var entries: [Entry] = []

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        if let data = defaults.data(forKey: Self.key),
           let stored = try? JSONDecoder().decode([Entry].self, from: data) {
            entries = stored
        }
    }

    var lastSync: Date? { entries.first?.date }

    func record(_ entry: Entry) {
        entries.insert(entry, at: 0)
        if entries.count > Self.limit { entries.removeLast(entries.count - Self.limit) }
        if let data = try? JSONEncoder().encode(entries) {
            defaults.set(data, forKey: Self.key)
        }
    }

    func clear() {
        entries = []
        defaults.removeObject(forKey: Self.key)
    }
}
