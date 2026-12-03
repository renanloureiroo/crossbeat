import SwiftUI
import UIKit
import UserNotifications

/// research.md R6: the role decides which Bluetooth manager exists in this process.
enum ProbeRole: String, CaseIterable, Identifiable {
    case linkCentral = "link-central"
    case linkPeripheral = "link-peripheral"
    case notifierOnly = "notifier-only"

    var id: String { rawValue }
}

/// Fixed for the life of the process. Switching roles tears the managers down,
/// cancels pending connections and asks the developer to reopen the app, so a new
/// process starts with only the new role's manager (and its own restoration id).
@MainActor
@Observable
final class ProbeModel {
    static let roleKey = "role"

    let role: ProbeRole
    let notifier = TestNotifier()
    private(set) var central: CentralLink?
    private(set) var peripheral: PeripheralLink?
    private(set) var nextRole: ProbeRole?

    init() {
        role = ProbeRole(rawValue: UserDefaults.standard.string(forKey: Self.roleKey) ?? "") ?? .notifierOnly
        switch role {
        case .linkCentral: central = CentralLink()
        case .linkPeripheral: peripheral = PeripheralLink()
        case .notifierOnly: break // no Bluetooth manager, no restoration identifier
        }
    }

    func switchRole(to new: ProbeRole) {
        guard new != role || nextRole != nil else { return }
        UserDefaults.standard.set(new.rawValue, forKey: Self.roleKey)
        central?.shutdown()
        peripheral?.shutdown()
        central = nil
        peripheral = nil
        nextRole = new
    }

    static var appVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
    }
}

/// Created at launch, also when iOS relaunches the app in background for Core Bluetooth
/// state restoration, so the manager with the restoration id exists before any UI.
@MainActor
final class AppDelegate: NSObject, UIApplicationDelegate {
    let model = ProbeModel()

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = model.notifier
        return true
    }
}

@main
struct ProbeApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    var body: some Scene {
        WindowGroup {
            ContentView(model: delegate.model)
        }
    }
}
