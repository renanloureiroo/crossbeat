#if DEBUG
import Foundation

/// Demo mode (spec 006, FR-004), compiled only into debug builds. Launching with
/// `-CrossbeatDemo YES` shows sample state, used for the store screenshots:
///
///     xcrun simctl launch <device> com.renanloureiroo.crossbeat -CrossbeatDemo YES -CrossbeatDemoTab saude
///
/// In demo mode the app never creates the `CBPeripheralManager` and never touches HealthKit,
/// Contacts, the camera or the notification center: each of those entry points checks
/// `DemoMode.isActive` and returns. Nothing is read from or written to the real preferences.
enum DemoMode {
    /// Launch arguments land in the argument domain of `UserDefaults`.
    static let isActive = UserDefaults.standard.bool(forKey: "CrossbeatDemo")

    /// `-CrossbeatDemoTab status|saude|recursos`: the tab shown at launch.
    static var initialTab: AppTab? {
        guard isActive else { return nil }
        switch UserDefaults.standard.string(forKey: "CrossbeatDemoTab")?.lowercased() {
        case "status": return .status
        case "saude", "saúde": return .health
        case "recursos": return .features
        default: return nil
        }
    }

    /// An empty, throwaway preferences suite, so the demo neither reads nor changes real choices.
    static func makeDefaults() -> UserDefaults {
        let suite = "\(AppIdentifier.bundle).demo"
        guard let defaults = UserDefaults(suiteName: suite) else { return .standard }
        defaults.removePersistentDomain(forName: suite)
        return defaults
    }
}
#endif
