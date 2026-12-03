import SwiftUI
import UIKit
import UserNotifications

@main
struct CrossbeatApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(appDelegate.model)
        }
    }
}

/// Starts the Bluetooth service at launch, which state restoration needs when iOS relaunches the
/// app in the background, and sets the notification delegate before launch finishes.
final class AppDelegate: NSObject, UIApplicationDelegate {
    let model = AppModel.shared

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        Theme.applyBarAppearance()
        #if DEBUG
        if DemoMode.isActive { return true }  // sample state only (see DemoMode)
        #endif
        UNUserNotificationCenter.current().delegate = model.notifications
        model.launch()
        return true
    }
}
