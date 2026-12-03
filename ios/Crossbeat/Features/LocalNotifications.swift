import Foundation
import UIKit
import UserNotifications

/// Local notifications: "Ligar para <nome>" (CallContact) and the find-device fallback.
/// Also the notification center delegate: tapping a call notification opens `tel:`.
@MainActor
@Observable
final class LocalNotifications: NSObject {
    nonisolated static let telKey = "tel"

    private(set) var status: UNAuthorizationStatus = .notDetermined

    override init() {
        super.init()
        Task { await refresh() }
    }

    var isAuthorized: Bool { status == .authorized || status == .provisional || status == .ephemeral }

    func refresh() async {
        #if DEBUG
        if DemoMode.isActive { return }
        #endif
        status = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
    }

    @discardableResult
    func requestAuthorization() async -> Bool {
        #if DEBUG
        if DemoMode.isActive { return isAuthorized }
        #endif
        let granted = (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false
        await refresh()
        return granted
    }

    /// Posts a notification right away. Returns `false` when it could not be scheduled.
    @discardableResult
    func post(id: String, title: String, body: String, userInfo: [String: String] = [:]) async -> Bool {
        #if DEBUG
        if DemoMode.isActive { return false }
        #endif
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = .default
        content.userInfo = userInfo
        content.interruptionLevel = .active
        let request = UNNotificationRequest(identifier: id, content: content, trigger: nil)
        do {
            try await UNUserNotificationCenter.current().add(request)
            return true
        } catch {
            return false
        }
    }

    func remove(id: String) {
        #if DEBUG
        if DemoMode.isActive { return }
        #endif
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [id])
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: [id])
    }

    /// `tel:` URL from a phone number as typed in Contacts ("+55 11 91234-5678").
    static func telURL(for number: String) -> URL? {
        let allowed = Set("0123456789+*#,;")
        let digits = String(number.filter { allowed.contains($0) })
        guard !digits.isEmpty else { return nil }
        return URL(string: "tel:\(digits)")
    }
}

#if DEBUG
extension LocalNotifications {
    /// Demo mode: notifications allowed, without asking the notification center.
    func loadDemoState() {
        status = .authorized
    }
}
#endif

extension LocalNotifications: UNUserNotificationCenterDelegate {
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse
    ) async {
        guard response.actionIdentifier == UNNotificationDefaultActionIdentifier,
              let number = response.notification.request.content.userInfo[Self.telKey] as? String
        else { return }
        await MainActor.run {
            guard let url = Self.telURL(for: number) else { return }
            UIApplication.shared.open(url)
        }
    }
}
