import CrossbeatProtocol
import Foundation

/// Per-type source choice (spec 003, US3), kept in UserDefaults. Defaults: the watch for steps
/// and distance, Samsung Health for active calories (spec 006, US2). A stored choice is kept.
@MainActor
@Observable
final class SourcePreferences {
    private static let key = "health.sourceSelection"

    var selection: SourceSelection {
        didSet { save() }
    }

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        if let data = defaults.data(forKey: Self.key),
           let stored = try? JSONDecoder().decode(SourceSelection.self, from: data) {
            selection = stored
        } else {
            selection = SourceSelection()
        }
    }

    private func save() {
        if let data = try? JSONEncoder().encode(selection) {
            defaults.set(data, forKey: Self.key)
        }
    }
}

extension PreferredSource {
    var label: String {
        switch self {
        case .watch: "Relógio"
        case .samsungHealth: "Samsung Health"
        }
    }

    /// Short name for the segmented control.
    var shortLabel: String {
        switch self {
        case .watch: "Relógio"
        case .samsungHealth: "Samsung"
        }
    }
}
