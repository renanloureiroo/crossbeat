import Foundation
import UIKit

/// Commands sent from the Mac, so the developer does not have to tap through each step.
///
///     xcrun devicectl device process launch --device <id> \
///         --payload-url 'crossbeatprobe://series?count=5&interval=1' dev.crossbeat.probe
///
/// Actions: `series?count=N&interval=M`, `burst`, `reschedule`, `cancel`, `status`,
/// `role?name=<link-central|link-peripheral|notifier-only>` (then relaunch the app).
/// After every action the app writes `Documents/status.json`, read on the Mac with
/// `xcrun devicectl device copy from --domain-type appDataContainer`.
@MainActor
enum RemoteControl {
    static func handle(_ url: URL, model: ProbeModel) async {
        guard url.scheme == "crossbeatprobe" else { return }
        let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        func int(_ name: String) -> Int? { items.first { $0.name == name }?.value.flatMap(Int.init) }
        switch url.host {
        case "series":
            await model.notifier.scheduleSeries(count: int("count") ?? 5, intervalMinutes: Double(int("interval") ?? 1))
        case "burst":
            await model.notifier.burst()
        case "reschedule":
            await model.notifier.rescheduleDelivered()
        case "cancel":
            await model.notifier.cancelPending()
        case "role":
            if let name = items.first(where: { $0.name == "name" })?.value, let role = ProbeRole(rawValue: name) {
                model.switchRole(to: role)
            }
        default:
            await model.notifier.refresh()
        }
        writeStatus(model: model, action: url.host ?? "status")
    }

    static func writeStatus(model: ProbeModel, action: String) {
        var status: [String: Any] = [
            "ts": ISO8601DateFormatter().string(from: Date()),
            "action": action,
            "ios": UIDevice.current.systemVersion,
            "app": ProbeModel.appVersion,
            "role": model.role.rawValue,
            "nextRole": model.nextRole?.rawValue ?? "",
            "notificationsAuthorized": model.notifier.authorized,
            "pending": model.notifier.pending,
            "firstFire": model.notifier.firstFire ?? "",
            "message": model.notifier.message,
        ]
        if let p = model.peripheral {
            status["bluetooth"] = p.bluetooth
            status["advertising"] = p.advertising
            status["restored"] = p.restored
        }
        if let c = model.central {
            status["bluetooth"] = c.bluetooth
            status["connection"] = c.connection
            status["ancsAuthorized"] = c.ancsAuthorized.map { $0 ? "yes" : "no" } ?? ""
            status["restored"] = c.restored
        }
        guard let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first,
              let data = try? JSONSerialization.data(withJSONObject: status, options: [.prettyPrinted, .sortedKeys])
        else { return }
        try? data.write(to: dir.appendingPathComponent("status.json"), options: .atomic)
    }
}
