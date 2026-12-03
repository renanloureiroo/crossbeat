import CrossbeatProtocol
import Foundation

/// Notification filter per app (spec 005, US2; docs/protocolo.md, "Filtros"). The watch owns the
/// muted list: the screen shows exactly the `muted` state of the latest `AppCatalog`. A toggle on
/// the iPhone sends `NotificationFilter` with the full proposed list; the watch applies it and
/// answers with an updated `AppCatalog`. Until then the toggle shows the proposed state.
@MainActor
@Observable
final class FiltersFeature {
    struct App: Codable, Identifiable, Hashable {
        let id: String
        var name: String
        var muted: Bool
    }

    private static let key = "filters.catalog"

    /// The latest catalog from the watch, sorted by name. Persisted so the screen is not empty
    /// while the watch is away.
    private(set) var apps: [App] = []
    private(set) var catalogDate: Date?
    /// A proposal sent to the watch and not yet confirmed by a new catalog.
    private(set) var isAwaitingWatch = false

    @ObservationIgnored private let session: Session
    @ObservationIgnored private let defaults: UserDefaults

    init(session: Session, defaults: UserDefaults = .standard) {
        self.session = session
        self.defaults = defaults
        if let data = defaults.data(forKey: Self.key),
           let stored = try? JSONDecoder().decode([App].self, from: data) {
            apps = stored
        }
    }

    var canEdit: Bool { session.supports(.notificationFilter) }

    /// `AppCatalog` from the watch: the source of truth.
    func update(_ catalog: AppCatalog) {
        apps = catalog.apps
            .map { App(id: $0.appId, name: $0.displayName.isEmpty ? $0.appId : $0.displayName, muted: $0.muted) }
            .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        catalogDate = Date()
        isAwaitingWatch = false
        if let data = try? JSONEncoder().encode(apps) {
            defaults.set(data, forKey: Self.key)
        }
    }

    #if DEBUG
    /// Demo mode: a sample catalog, as if the watch had sent it at `date`.
    func loadDemoState(_ catalog: AppCatalog, receivedAt date: Date) {
        update(catalog)
        catalogDate = date
    }
    #endif

    /// The user toggled an app: propose the full muted list to the watch.
    func setMuted(_ muted: Bool, for appId: String) {
        guard let index = apps.firstIndex(where: { $0.id == appId }), apps[index].muted != muted else { return }
        var proposal = apps
        proposal[index].muted = muted
        let mutedIds = proposal.filter(\.muted).map(\.id).sorted()
        guard session.send(.notificationFilter(NotificationFilter(mutedAppIds: mutedIds)), requiring: .notificationFilter) else {
            return
        }
        apps = proposal  // optimistic; the next AppCatalog confirms or corrects it
        isAwaitingWatch = true
    }
}
