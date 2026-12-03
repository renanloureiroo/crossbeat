import CoreBluetooth
import CrossbeatProtocol
import Foundation

/// Owns the link, the session and every feature, and routes incoming messages.
@MainActor
@Observable
final class AppModel {
    /// The one model of the process: the app delegate launches it, the views observe it and the
    /// App Intents reach it when iOS runs them in the background.
    static let shared = AppModel()

    let peripheral: PeripheralService
    let session: Session
    let notifications: LocalNotifications
    let health: HealthWriter
    let findDevice: FindDeviceFeature
    let camera: CameraController
    let contacts: ContactsFeature
    let filters: FiltersFeature
    let battery: DeviceStatusFeature

    init() {
        #if DEBUG
        // Demo mode keeps its sample state in a throwaway suite, away from the real preferences.
        let defaults = DemoMode.isActive ? DemoMode.makeDefaults() : UserDefaults.standard
        #else
        let defaults = UserDefaults.standard
        #endif
        let peripheral = PeripheralService()
        let session = Session(transport: peripheral)
        let notifications = LocalNotifications()
        self.peripheral = peripheral
        self.session = session
        self.notifications = notifications
        health = HealthWriter(
            preferences: SourcePreferences(defaults: defaults),
            history: SyncHistory(defaults: defaults)
        )
        findDevice = FindDeviceFeature(session: session, notifications: notifications)
        camera = CameraController()
        contacts = ContactsFeature(session: session, notifications: notifications, defaults: defaults)
        filters = FiltersFeature(session: session, defaults: defaults)
        battery = DeviceStatusFeature(session: session)
        session.router = self
        camera.onStateChange = { [weak self] state in self?.sendCameraState(state) }
        camera.onPreviewFrame = { [weak self] preview, handedOff in
            self?.session.sendPreview(preview, onHandedOff: handedOff) ?? false
        }
        #if DEBUG
        if DemoMode.isActive { loadDemoState() }
        #endif
    }

    /// Called from `application(_:didFinishLaunchingWithOptions:)`, also when iOS relaunches the
    /// app in the background for Bluetooth state restoration. The manager is created right away
    /// unless Bluetooth was never asked, so the permission prompt comes with an explanation.
    func launch() {
        #if DEBUG
        if DemoMode.isActive { return }  // sample state only: no battery monitoring, no Bluetooth
        #endif
        battery.start()
        if !PeripheralService.needsAuthorizationPrompt { peripheral.start() }
    }

    /// Result of "Buscar relógio" or "Parar de tocar" run from an App Intent.
    enum FindWatchOutcome: Equatable {
        case sent
        /// Bluetooth was never allowed for the app (or was denied): the user has to open it.
        case bluetoothNotAllowed
        /// No watch subscribed within `intentWatchTimeout`.
        case watchOutOfReach
    }

    /// How long an App Intent waits for the watch after iOS launched the app in the background.
    static let intentWatchTimeout: Duration = .seconds(6)

    /// "Buscar relógio" (`ring: true`) and "Parar de tocar" (`ring: false`) from an App Intent
    /// (spec 006, FR-012). iOS may have launched the app in the background just for this, so the
    /// link is brought up the same way as on a state-restoration launch, and the intent waits a
    /// bounded time for the watch. It never creates the Bluetooth manager when Bluetooth is not
    /// already allowed: the permission prompt only comes from the button in the app.
    func findWatchFromIntent(ring: Bool) async -> FindWatchOutcome {
        guard PeripheralService.isAuthorized else { return .bluetoothNotAllowed }
        launch()  // does nothing when the link is already up
        guard await waitForWatch(supporting: .findDevice, timeout: Self.intentWatchTimeout) else {
            return .watchOutOfReach
        }
        return findDevice.setFindingWatch(ring) ? .sent : .watchOutOfReach
    }

    /// Waits until a ready watch negotiated `capability`, or the timeout passes.
    private func waitForWatch(supporting capability: Capability, timeout: Duration) async -> Bool {
        let clock = ContinuousClock()
        let deadline = clock.now.advanced(by: timeout)
        while !session.supports(capability) {
            guard clock.now < deadline else { return false }
            do {
                try await Task.sleep(for: .milliseconds(150))
            } catch {
                return false  // the intent was cancelled
            }
        }
        return true
    }

    /// The user tapped "Permitir Bluetooth".
    func startBluetooth() {
        peripheral.start()
    }

    func scenePhaseChanged(active: Bool) {
        #if DEBUG
        if DemoMode.isActive { return }
        #endif
        camera.scenePhaseChanged(active: active)
        if active {
            health.refreshStatuses()
            Task {
                await notifications.refresh()
                await contacts.refresh()
            }
        }
    }

    private func sendCameraState(_ state: CameraState, to peer: UUID? = nil) {
        guard session.supports(.camera) || peer != nil else { return }
        let send: (CameraState) -> Bool = { [session] state in
            if let peer { return session.reply(.cameraState(state), to: peer) }
            return session.send(.cameraState(state), requiring: .camera)
        }
        if !send(state), !state.thumbnailJpeg.isEmpty {
            // Too big for this link (small MTU): send the state without the thumbnail.
            var smaller = state
            smaller.thumbnailJpeg = Data()
            _ = send(smaller)
        }
    }
}

extension AppModel: SessionRouter {
    func session(_ session: Session, didBecomeReadyWith peer: UUID) {
        battery.sessionDidBecomeReady(peer: peer)
    }

    func session(_ session: Session, didReceive body: Envelope.Body, from peer: UUID) {
        switch body {
        case .deviceStatus(let status):
            battery.receive(status)
        case .healthBatch(let batch):
            health.enqueue(batch) { [weak self] acked in
                self?.session.reply(.healthAck(HealthAck(syncIds: acked)), to: peer)
            }
        case .findDevice(let message):
            findDevice.handleRemote(message)
        case .cameraCommand(let command):
            Task {
                let state = await camera.handle(command)
                sendCameraState(state, to: peer)
            }
        case .contactsRequest:
            Task { await contacts.sendToWatch(peer: peer) }
        case .callContact(let call):
            Task { await contacts.handleCall(call) }
        case .appCatalog(let catalog):
            filters.update(catalog)
        case .hello, .healthAck, .cameraState, .cameraPreview, .contactsList, .notificationFilter:
            break  // not sent to the iPhone (Hello is handled by the session)
        }
    }

    func sessionDidLosePeer(_ session: Session) {
        guard !session.isReady else { return }
        camera.sessionDidEnd()
        findDevice.sessionDidEnd()
        battery.sessionDidEnd()
    }
}
