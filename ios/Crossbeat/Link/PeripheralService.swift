import CoreBluetooth
import CrossbeatProtocol
import Foundation
import os

/// Events from the GATT service to the session layer.
@MainActor
protocol PeripheralServiceDelegate: AnyObject {
    /// A watch subscribed to `tx`. `restored` is true when iOS relaunched the app and handed the
    /// subscription back through state restoration (the watch will not send `Hello` again).
    func peripheralService(_ service: PeripheralService, didSubscribe central: UUID, restored: Bool)
    func peripheralService(_ service: PeripheralService, didUnsubscribe central: UUID)
    func peripheralService(_ service: PeripheralService, didReceive frame: Data, from central: UUID)
}

/// The Crossbeat GATT service (docs/protocolo.md): the iPhone is the peripheral, the watch the
/// central (ADR 0005). Advertises the service UUID so the watch finds the iPhone, keeps working in
/// the background with `bluetooth-peripheral` and state restoration, and sends frames with flow
/// control (`updateValue` + `peripheralManagerIsReady(toUpdateSubscribers:)`).
@MainActor
@Observable
final class PeripheralService: NSObject {
    enum BluetoothStatus: Equatable {
        case notStarted, unknown, resetting, unsupported, unauthorized, poweredOff, poweredOn
    }

    enum SendResult: Equatable {
        case queued, notConnected, tooLarge, busy
    }

    static let restoreIdentifier = "com.renanloureiroo.crossbeat.peripheral"
    static let serviceUUID = CBUUID(string: "C7B30001-0B7E-4F43-8F70-F8D479D5034E")
    static let rxUUID = CBUUID(string: "C7B30002-0B7E-4F43-8F70-F8D479D5034E")
    static let txUUID = CBUUID(string: "C7B30003-0B7E-4F43-8F70-F8D479D5034E")
    static let infoUUID = CBUUID(string: "C7B30004-0B7E-4F43-8F70-F8D479D5034E")
    static let localName = "Crossbeat"
    /// `info`: framing version and highest protocol version.
    static let infoValue = Data([CrossbeatProtocolInfo.framingVersion, UInt8(CrossbeatProtocolInfo.protocolVersion)])
    /// Upper bound of queued frames, so a stalled link cannot grow memory without limit.
    static let maxPendingFrames = 4096

    private(set) var bluetooth: BluetoothStatus = .notStarted
    private(set) var isAdvertising = false
    private(set) var subscriberCount = 0
    /// When the first watch subscribed to `tx` in the current connection.
    private(set) var connectedSince: Date?
    /// When the last watch went away.
    private(set) var disconnectedSince: Date?
    /// Last write or subscription from a watch.
    private(set) var lastSeen: Date?
    private(set) var wasRestored = false
    private(set) var lastError: String?

    @ObservationIgnored weak var delegate: PeripheralServiceDelegate?
    @ObservationIgnored private var manager: CBPeripheralManager?
    @ObservationIgnored private var tx: CBMutableCharacteristic?
    @ObservationIgnored private var subscribers: [UUID: CBCentral] = [:]
    @ObservationIgnored private var pending: [(central: UUID, frame: Data, isPreview: Bool)] = []
    /// Called once the camera preview frame in the queue was handed to Core Bluetooth or dropped.
    /// Not `nil` while a preview frame is in flight; there is never more than one.
    @ObservationIgnored private var previewHandedOff: (@MainActor () -> Void)?
    @ObservationIgnored private var messageIds = MessageIdGenerator(start: UInt16.random(in: 0...UInt16.max))
    /// Service handed back by state restoration: do not add it again.
    @ObservationIgnored private var restoredService = false
    @ObservationIgnored private var restoredSubscribers: [CBCentral] = []
    @ObservationIgnored private let log = Logger(subsystem: AppIdentifier.bundle, category: "peripheral")

    var isStarted: Bool {
        #if DEBUG
        if DemoMode.isActive { return true }
        #endif
        return manager != nil
    }

    var isConnected: Bool { subscriberCount > 0 }

    /// Creating the manager shows the Bluetooth permission prompt the first time.
    static var needsAuthorizationPrompt: Bool { CBManager.authorization == .notDetermined }

    /// Whether the user already allowed Bluetooth for the app.
    static var isAuthorized: Bool { CBManager.authorization == .allowedAlways }

    func start() {
        #if DEBUG
        if DemoMode.isActive { return }  // the demo never creates the manager
        #endif
        guard manager == nil else { return }
        bluetooth = .unknown
        manager = CBPeripheralManager(
            delegate: self,
            queue: nil,  // main queue: every delegate call runs on the main actor
            options: [
                CBPeripheralManagerOptionRestoreIdentifierKey: Self.restoreIdentifier,
                CBPeripheralManagerOptionShowPowerAlertKey: true,
            ]
        )
    }

    // MARK: Sending

    /// Largest Envelope that fits in one message to this central (255 chunks).
    func maxPayloadSize(for central: UUID) -> Int {
        guard let subscriber = subscribers[central] else { return 0 }
        return Framing.maxPayloadSize(chunkSize: Framing.chunkSize(maximumUpdateValueLength: subscriber.maximumUpdateValueLength))
    }

    /// Splits a serialized Envelope into frames and queues them for one central.
    @discardableResult
    func send(_ payload: Data, to central: UUID) -> SendResult {
        guard let subscriber = subscribers[central], tx != nil else { return .notConnected }
        let chunkSize = Framing.chunkSize(maximumUpdateValueLength: subscriber.maximumUpdateValueLength)
        let frames: [Data]
        do {
            frames = try Framing.split(payload, messageId: messageIds.next(), chunkSize: chunkSize)
        } catch {
            return .tooLarge
        }
        guard pending.count + frames.count <= Self.maxPendingFrames else { return .busy }
        pending.append(contentsOf: frames.map { (central, $0, false) })
        flush()
        return .queued
    }

    /// Sends one camera preview frame, best effort (docs/protocolo.md, "Câmera"). The frame only
    /// enters the transmit queue when the queue is empty, so preview never piles up and any other
    /// message waits behind at most one preview frame. Returns `.busy` when something is still
    /// queued and `.tooLarge` when the frame does not fit the link: in both cases the caller
    /// drops the frame. `onHandedOff` runs once the whole frame was handed to Core Bluetooth, or
    /// dropped because the watch went away.
    func sendPreview(_ payload: Data, to central: UUID, onHandedOff: @escaping @MainActor () -> Void) -> SendResult {
        guard let subscriber = subscribers[central], tx != nil else { return .notConnected }
        guard pending.isEmpty, previewHandedOff == nil else { return .busy }
        let chunkSize = Framing.chunkSize(maximumUpdateValueLength: subscriber.maximumUpdateValueLength)
        guard let frames = try? Framing.split(payload, messageId: messageIds.next(), chunkSize: chunkSize) else {
            return .tooLarge
        }
        previewHandedOff = onHandedOff
        pending.append(contentsOf: frames.map { (central, $0, true) })
        flush()
        return .queued
    }

    /// Tells the camera when no chunk of its preview frame is left in the queue.
    private func settlePreview() {
        guard let handedOff = previewHandedOff, !pending.contains(where: \.isPreview) else { return }
        previewHandedOff = nil
        handedOff()
    }

    private func flush() {
        defer { settlePreview() }
        guard let manager, let tx else {
            pending.removeAll()
            return
        }
        var sent = 0
        while sent < pending.count {
            let item = pending[sent]
            guard let central = subscribers[item.central] else {
                sent += 1  // the central went away: drop its frames
                continue
            }
            if !manager.updateValue(item.frame, for: tx, onSubscribedCentrals: [central]) {
                break  // transmit queue full: resume in peripheralManagerIsReady
            }
            sent += 1
        }
        pending.removeFirst(sent)
    }

    // MARK: Publishing

    private func publish() {
        guard let manager, manager.state == .poweredOn else { return }
        if restoredService {
            restoredService = false
            if !manager.isAdvertising { startAdvertising() } else { isAdvertising = true }
            let restored = restoredSubscribers
            restoredSubscribers = []
            for central in restored { register(central, restored: true) }
            return
        }
        // A fresh start or Bluetooth coming back on: the local database may be gone, so rebuild it.
        manager.stopAdvertising()
        manager.removeAllServices()
        let rx = CBMutableCharacteristic(
            type: Self.rxUUID, properties: [.write, .writeWithoutResponse], value: nil,
            permissions: [.writeEncryptionRequired]
        )
        let tx = CBMutableCharacteristic(
            type: Self.txUUID, properties: [.notify], value: nil, permissions: [.readEncryptionRequired]
        )
        let info = CBMutableCharacteristic(
            type: Self.infoUUID, properties: [.read], value: Self.infoValue, permissions: [.readable]
        )
        let service = CBMutableService(type: Self.serviceUUID, primary: true)
        service.characteristics = [rx, tx, info]
        self.tx = tx
        manager.add(service)  // advertising starts in didAdd
    }

    private func startAdvertising() {
        manager?.startAdvertising([
            CBAdvertisementDataServiceUUIDsKey: [Self.serviceUUID],
            CBAdvertisementDataLocalNameKey: Self.localName,
        ])
    }

    private func register(_ central: CBCentral, restored: Bool) {
        let isNew = subscribers[central.identifier] == nil
        subscribers[central.identifier] = central
        subscriberCount = subscribers.count
        let now = Date()
        lastSeen = now
        if connectedSince == nil { connectedSince = now }
        disconnectedSince = nil
        if isNew || !restored {
            delegate?.peripheralService(self, didSubscribe: central.identifier, restored: restored)
        }
    }

    private func unregister(_ id: UUID) {
        guard subscribers.removeValue(forKey: id) != nil else { return }
        subscriberCount = subscribers.count
        pending.removeAll { $0.central == id }
        settlePreview()
        if subscribers.isEmpty {
            connectedSince = nil
            disconnectedSince = Date()
        }
        delegate?.peripheralService(self, didUnsubscribe: id)
    }

    private static func status(of state: CBManagerState) -> BluetoothStatus {
        switch state {
        case .poweredOn: .poweredOn
        case .poweredOff: .poweredOff
        case .unauthorized: .unauthorized
        case .unsupported: .unsupported
        case .resetting: .resetting
        case .unknown: .unknown
        @unknown default: .unknown
        }
    }
}

#if DEBUG
extension PeripheralService {
    /// Demo mode: a watch connected since `connectedSince`, without a `CBPeripheralManager`.
    func loadDemoState(connectedSince: Date) {
        bluetooth = .poweredOn
        isAdvertising = true
        subscriberCount = 1
        self.connectedSince = connectedSince
        disconnectedSince = nil
        lastSeen = Date()
    }
}
#endif

// The manager uses the main queue, so the run-time isolation check of @preconcurrency holds.
extension PeripheralService: @preconcurrency CBPeripheralManagerDelegate {
    func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) {
        bluetooth = Self.status(of: peripheral.state)
        if peripheral.state == .poweredOn {
            publish()
        } else {
            isAdvertising = false
            for id in Array(subscribers.keys) { unregister(id) }
            pending.removeAll()
            settlePreview()
        }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, willRestoreState dict: [String: Any]) {
        wasRestored = true
        let services = dict[CBPeripheralManagerRestoredStateServicesKey] as? [CBMutableService] ?? []
        guard let service = services.first(where: { $0.uuid == Self.serviceUUID }),
              let tx = service.characteristics?.first(where: { $0.uuid == Self.txUUID }) as? CBMutableCharacteristic
        else { return }
        self.tx = tx
        restoredService = true
        restoredSubscribers = tx.subscribedCentrals ?? []
        isAdvertising = dict[CBPeripheralManagerRestoredStateAdvertisementDataKey] != nil
        log.info("restored service with \(self.restoredSubscribers.count) subscriber(s)")
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didAdd service: CBService, error: Error?) {
        if let error {
            lastError = error.localizedDescription
            log.error("add service failed: \(error.localizedDescription)")
            return
        }
        lastError = nil
        startAdvertising()
    }

    func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: Error?) {
        isAdvertising = error == nil
        if let error {
            lastError = error.localizedDescription
            log.error("advertising failed: \(error.localizedDescription)")
        }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral, didSubscribeTo characteristic: CBCharacteristic) {
        guard characteristic.uuid == Self.txUUID else { return }
        register(central, restored: false)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral, didUnsubscribeFrom characteristic: CBCharacteristic) {
        guard characteristic.uuid == Self.txUUID else { return }
        unregister(central.identifier)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveRead request: CBATTRequest) {
        // `info` has a static value and is answered by Core Bluetooth; nothing else is readable.
        peripheral.respond(to: request, withResult: .requestNotSupported)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveWrite requests: [CBATTRequest]) {
        guard let first = requests.first else { return }
        guard requests.allSatisfy({ $0.characteristic.uuid == Self.rxUUID && $0.offset == 0 }) else {
            peripheral.respond(to: first, withResult: requests.contains { $0.offset != 0 } ? .invalidOffset : .writeNotPermitted)
            return
        }
        peripheral.respond(to: first, withResult: .success)
        lastSeen = Date()
        for request in requests {
            guard let value = request.value else { continue }
            delegate?.peripheralService(self, didReceive: value, from: request.central.identifier)
        }
    }

    func peripheralManagerIsReady(toUpdateSubscribers peripheral: CBPeripheralManager) {
        flush()
    }
}
