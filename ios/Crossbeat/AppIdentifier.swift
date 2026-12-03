import Foundation

/// The identifier the app is running with, for log subsystems and preference suites. It follows
/// the bundle identifier, so a build signed with another id keeps its own names.
enum AppIdentifier {
    static let bundle = Bundle.main.bundleIdentifier ?? "com.renanloureiroo.crossbeat"
}
