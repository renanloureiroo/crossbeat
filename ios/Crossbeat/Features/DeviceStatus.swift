import CrossbeatProtocol
import UIKit

/// Battery of each side on the other (FR-006 of spec 005): the iPhone sends its `DeviceStatus`
/// at session start and when the level moves 5 points or the charger is plugged in or out, and
/// shows the watch battery from the watch's `DeviceStatus`.
@MainActor
@Observable
final class DeviceStatusFeature {
    private(set) var phone: DeviceStatus?
    private(set) var watch: DeviceStatus?
    private(set) var watchUpdatedAt: Date?

    @ObservationIgnored private let session: Session
    @ObservationIgnored private var lastSent: DeviceStatus?
    @ObservationIgnored private var observers: [NSObjectProtocol] = []

    init(session: Session) {
        self.session = session
    }

    func start() {
        guard observers.isEmpty else { return }
        UIDevice.current.isBatteryMonitoringEnabled = true
        let names = [UIDevice.batteryLevelDidChangeNotification, UIDevice.batteryStateDidChangeNotification]
        observers = names.map { name in
            NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.batteryChanged() }
            }
        }
        phone = Self.currentStatus()
    }

    /// Hello done: always send the current status.
    func sessionDidBecomeReady(peer: UUID) {
        guard let status = Self.currentStatus() else { return }
        phone = status
        if session.reply(.deviceStatus(status), to: peer) { lastSent = status }
    }

    func sessionDidEnd() {
        lastSent = nil
    }

    func receive(_ status: DeviceStatus) {
        watch = DeviceStatus(batteryPercent: min(status.batteryPercent, 100), charging: status.charging)
        watchUpdatedAt = Date()
    }

    private func batteryChanged() {
        guard let status = Self.currentStatus() else { return }
        phone = status
        guard session.isReady, BatteryReportPolicy.shouldReport(lastSent: lastSent, current: status) else { return }
        if session.send(.deviceStatus(status)) { lastSent = status }
    }

    #if DEBUG
    /// Demo mode: sample batteries (the simulator reports none).
    func loadDemoState(phone: DeviceStatus, watch: DeviceStatus) {
        self.phone = phone
        self.watch = watch
        watchUpdatedAt = Date()
    }
    #endif

    private static func currentStatus() -> DeviceStatus? {
        let device = UIDevice.current
        guard device.batteryLevel >= 0 else { return nil }  // unknown (simulator, monitoring off)
        let percent = UInt32((device.batteryLevel * 100).rounded())
        let charging = device.batteryState == .charging || device.batteryState == .full
        return DeviceStatus(batteryPercent: min(percent, 100), charging: charging)
    }
}
