#if DEBUG
import CrossbeatProtocol
import Foundation

extension AppModel {
    /// The sample state of demo mode: a connected watch, HealthKit authorized, a short sync
    /// history and a few apps in the notification filter. All of it is made up; none of it comes
    /// from Bluetooth, HealthKit, Contacts or the notification center.
    func loadDemoState() {
        let calendar = Calendar.current
        let today = calendar.startOfDay(for: Date())
        func time(daysAgo: Int = 0, _ hour: Int, _ minute: Int) -> Date {
            let day = calendar.date(byAdding: .day, value: -daysAgo, to: today) ?? today
            return calendar.date(bySettingHour: hour, minute: minute, second: 0, of: day) ?? day
        }

        let connectedSince = time(8, 12)
        peripheral.loadDemoState(connectedSince: connectedSince)
        session.loadDemoState(watchName: "Galaxy Watch8", appVersion: "0.1.0", since: connectedSince)
        battery.loadDemoState(
            phone: DeviceStatus(batteryPercent: 100, charging: false),
            watch: DeviceStatus(batteryPercent: 82, charging: false)
        )
        notifications.loadDemoState()

        // Oldest first: `record` puts each entry at the top.
        let entries: [(date: Date, saved: [String: Int])] = [
            (time(daysAgo: 1, 22, 10), ["Treinos": 1]),
            (time(8, 55), ["Frequência cardíaca": 36, "Passos": 9]),
            (time(9, 40), ["Sono": 9, "Frequência cardíaca": 48, "Passos": 12]),
        ]
        for entry in entries {
            health.history.record(SyncHistory.Entry(date: entry.date, saved: entry.saved))
        }

        let catalog = AppCatalog(apps: [
            AppInfo(appId: "com.apple.MobileSMS", displayName: "Mensagens"),
            AppInfo(appId: "com.apple.mobilemail", displayName: "Mail", muted: true),
            AppInfo(appId: "com.apple.mobilecal", displayName: "Calendário"),
        ])
        filters.loadDemoState(catalog, receivedAt: connectedSince)
    }
}
#endif
