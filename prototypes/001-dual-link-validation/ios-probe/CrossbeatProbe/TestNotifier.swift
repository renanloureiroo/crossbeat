import Foundation
import UserNotifications

/// Numbered local notifications `CB-IOS #NNNN` (research.md R10). The watch reads the app
/// identifier and the title through the ANCS Control Point and extracts the sequence.
///
/// - A series always starts at #0001; notification k fires at `first + (k - 1) * interval`,
///   which is what `tools/analyze.py --ios-start --ios-interval` assumes.
/// - iOS keeps at most 64 pending local notifications per app.
/// - The burst and the reschedule continue the numbering after the series.
@MainActor
@Observable
final class TestNotifier: NSObject, UNUserNotificationCenterDelegate {
    private static let idPrefix = "cb-ios-"
    private static let nextSeqKey = "nextSeq"
    private static let pendingLimit = 64

    var authorized = false
    var pending = 0
    var firstFire: String?
    var message = ""

    private let center = UNUserNotificationCenter.current()

    private var nextSeq: Int {
        get { max(1, UserDefaults.standard.integer(forKey: Self.nextSeqKey)) }
        set { UserDefaults.standard.set(newValue, forKey: Self.nextSeqKey) }
    }

    func requestAuthorization() async {
        do {
            authorized = try await center.requestAuthorization(options: [.alert, .sound, .badge])
        } catch {
            message = "Permissão negada: \(error.localizedDescription)"
        }
        await refresh()
    }

    func refresh() async {
        let settings = await center.notificationSettings()
        authorized = settings.authorizationStatus == .authorized
        pending = await center.pendingNotificationRequests().count
    }

    /// Schedules `count` notifications, `intervalMinutes` apart; the first fires in 1 minute.
    func scheduleSeries(count: Int, intervalMinutes: Double) async {
        let old = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(Self.idPrefix) }
        center.removePendingNotificationRequests(withIdentifiers: old)
        let others = await center.pendingNotificationRequests().count
        guard others + count <= Self.pendingLimit else {
            message = "Limite de \(Self.pendingLimit) notificações pendentes: reduza a quantidade."
            return
        }
        let first = Date().addingTimeInterval(60)
        for k in 1...count {
            let delay = 60 + Double(k - 1) * intervalMinutes * 60
            await add(seq: k, after: delay)
        }
        nextSeq = count + 1
        firstFire = Self.iso(first)
        message = "\(count) agendadas, de #0001 a #\(String(format: "%04d", count))."
        await refresh()
    }

    /// 20 notifications within 1 minute (spec edge case: burst).
    func burst() async {
        let start = nextSeq
        for i in 0..<20 {
            await add(seq: start + i, after: Double(i + 1) * 3)
        }
        nextSeq = start + 20
        message = "Rajada: #\(String(format: "%04d", start)) a #\(String(format: "%04d", start + 19))."
        await refresh()
    }

    /// Re-adds an already delivered notification with the same identifier (spec edge case).
    func rescheduleDelivered() async {
        let delivered = await center.deliveredNotifications()
            .filter { $0.request.identifier.hasPrefix(Self.idPrefix) }
            .sorted { $0.date > $1.date }
        guard let latest = delivered.first else {
            message = "Nenhuma notificação de teste entregue para reagendar."
            return
        }
        let request = UNNotificationRequest(
            identifier: latest.request.identifier,
            content: latest.request.content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)
        )
        do {
            try await center.add(request)
            message = "Reagendada \(latest.request.content.title) em 5 s, com o mesmo identificador."
        } catch {
            message = "Falha ao reagendar: \(error.localizedDescription)"
        }
        await refresh()
    }

    func cancelPending() async {
        let ids = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(Self.idPrefix) }
        center.removePendingNotificationRequests(withIdentifiers: ids)
        message = "\(ids.count) pendentes canceladas."
        await refresh()
    }

    private func add(seq: Int, after seconds: TimeInterval) async {
        let content = UNMutableNotificationContent()
        content.title = String(format: "CB-IOS #%04d", seq)
        content.body = "Crossbeat test notification"
        let request = UNNotificationRequest(
            identifier: Self.idPrefix + String(format: "%04d", seq),
            content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: seconds, repeats: false)
        )
        do {
            try await center.add(request)
        } catch {
            message = "Falha ao agendar #\(seq): \(error.localizedDescription)"
        }
    }

    private static func iso(_ date: Date) -> String {
        let f = ISO8601DateFormatter()
        f.timeZone = .current
        f.formatOptions = [.withInternetDateTime]
        return f.string(from: date)
    }

    // Show test notifications as banners while the app is in foreground too.
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .list]
    }
}
