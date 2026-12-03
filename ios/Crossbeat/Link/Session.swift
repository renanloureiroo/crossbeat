import CrossbeatProtocol
import Foundation
import UIKit
import os

/// Receives the messages of a ready session (feature handlers live in AppModel).
@MainActor
protocol SessionRouter: AnyObject {
    func session(_ session: Session, didBecomeReadyWith peer: UUID)
    func session(_ session: Session, didReceive body: Envelope.Body, from peer: UUID)
    func sessionDidLosePeer(_ session: Session)
}

/// The message channel over the Crossbeat GATT service (docs/protocolo.md, "Sessão"):
/// per-watch reassembly, the `Hello` exchange and dispatch of every other body.
@MainActor
@Observable
final class Session {
    enum Handshake: Equatable {
        /// `tx` subscribed; waiting for the watch `Hello`.
        case waitingHello
        /// `Hello` exchanged.
        case ready
        /// Restored by iOS after a relaunch: the watch said `Hello` to a previous process.
        case restored
        /// No common protocol version.
        case incompatible
    }

    struct Peer: Identifiable, Equatable {
        let id: UUID
        var handshake: Handshake = .waitingHello
        var name: String?
        var appVersion: String?
        var capabilities: Set<Capability> = []
        var version: UInt32?
        var since = Date()
    }

    static let localCapabilities: [Capability] = [.health, .findDevice, .camera, .contacts, .notificationFilter]

    /// Connected watches, in the order they subscribed. In practice there is one.
    private(set) var peers: [Peer] = []

    @ObservationIgnored weak var router: SessionRouter?
    @ObservationIgnored let transport: PeripheralService
    @ObservationIgnored private var reassemblers: [UUID: Reassembler] = [:]
    @ObservationIgnored private let log = Logger(subsystem: AppIdentifier.bundle, category: "session")

    init(transport: PeripheralService) {
        self.transport = transport
        transport.delegate = self
    }

    /// The watch shown in the UI.
    var watch: Peer? { peers.first }

    var isReady: Bool { peers.contains { $0.handshake == .ready || $0.handshake == .restored } }

    /// Capabilities negotiated with the connected watch (FR-008 of spec 005).
    var capabilities: Set<Capability> {
        peers.filter { $0.handshake == .ready || $0.handshake == .restored }
            .reduce(into: Set<Capability>()) { $0.formUnion($1.capabilities) }
    }

    func supports(_ capability: Capability) -> Bool { capabilities.contains(capability) }

    var localHello: Hello {
        Hello(
            appVersion: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0",
            supportedVersions: CrossbeatProtocolInfo.supportedVersions,
            capabilities: Self.localCapabilities,
            deviceName: UIDevice.current.name
        )
    }

    // MARK: Sending

    /// Sends to every ready watch (that negotiated `capability`, when given).
    @discardableResult
    func send(_ body: Envelope.Body, requiring capability: Capability? = nil) -> Bool {
        var sent = false
        for peer in peers where peer.handshake == .ready || peer.handshake == .restored {
            if let capability, !peer.capabilities.contains(capability) { continue }
            sent = reply(body, to: peer.id) || sent
        }
        return sent
    }

    /// Sends to one watch.
    @discardableResult
    func reply(_ body: Envelope.Body, to peer: UUID) -> Bool {
        let payload = Envelope(body: body).serializedData()
        let result = transport.send(payload, to: peer)
        if result != .queued { log.error("send failed: \(String(describing: result))") }
        return result == .queued
    }

    /// Sends one live camera preview frame to the watch that negotiated the camera, best effort:
    /// returns `false` when the link is busy with other messages or the frame does not fit, and
    /// the frame is dropped. `onHandedOff` runs when the link took (or dropped) the whole frame.
    func sendPreview(_ preview: CameraPreview, onHandedOff: @escaping @MainActor () -> Void) -> Bool {
        let ready = peers.first {
            ($0.handshake == .ready || $0.handshake == .restored) && $0.capabilities.contains(.camera)
        }
        guard let ready else { return false }
        let payload = Envelope(body: .cameraPreview(preview)).serializedData()
        return transport.sendPreview(payload, to: ready.id, onHandedOff: onHandedOff) == .queued
    }

    /// Largest Envelope one message to this watch can carry.
    func maxPayloadSize(for peer: UUID) -> Int { transport.maxPayloadSize(for: peer) }

    // MARK: Receiving

    private func handle(_ envelope: Envelope, from id: UUID) {
        guard let body = envelope.body else { return }  // unknown body types are ignored
        if case .hello(let hello) = body {
            handleHello(hello, from: id)
            return
        }
        guard let index = peers.firstIndex(where: { $0.id == id }) else { return }
        if peers[index].handshake == .waitingHello {
            // A message before Hello (for example after the app was relaunched without a
            // restored subscription): answer with our Hello and carry on.
            peers[index].handshake = .restored
            peers[index].capabilities = Set(Self.localCapabilities)
            reply(.hello(localHello), to: id)
            router?.session(self, didBecomeReadyWith: id)
        }
        guard peers[index].handshake != .incompatible else { return }
        router?.session(self, didReceive: body, from: id)
    }

    private func handleHello(_ hello: Hello, from id: UUID) {
        let local = localHello
        let negotiation = Negotiation(local: local, remote: hello)
        if !peers.contains(where: { $0.id == id }) { peers.append(Peer(id: id)) }
        guard let index = peers.firstIndex(where: { $0.id == id }) else { return }
        peers[index].name = hello.deviceName.isEmpty ? nil : hello.deviceName
        peers[index].appVersion = hello.appVersion.isEmpty ? nil : hello.appVersion
        peers[index].version = negotiation.version
        peers[index].capabilities = negotiation.capabilities
        // Always answer, so the watch learns our versions even when there is no common one.
        reply(.hello(local), to: id)
        guard negotiation.version != nil else {
            peers[index].handshake = .incompatible
            log.error("no common protocol version")
            return
        }
        peers[index].handshake = .ready
        router?.session(self, didBecomeReadyWith: id)
    }
}

#if DEBUG
extension Session {
    /// Demo mode: a ready watch with every capability. Nothing can be sent to it, because the
    /// transport has no subscriber.
    func loadDemoState(watchName: String, appVersion: String, since: Date) {
        var peer = Peer(id: UUID())
        peer.handshake = .ready
        peer.name = watchName
        peer.appVersion = appVersion
        peer.capabilities = Set(Self.localCapabilities)
        peer.version = CrossbeatProtocolInfo.supportedVersions.max()
        peer.since = since
        peers = [peer]
    }
}
#endif

extension Session: PeripheralServiceDelegate {
    func peripheralService(_ service: PeripheralService, didSubscribe central: UUID, restored: Bool) {
        reassemblers[central] = Reassembler()
        peers.removeAll { $0.id == central }
        var peer = Peer(id: central)
        if restored {
            // iOS relaunched us with the watch still subscribed; it will not send Hello again.
            peer.handshake = .restored
            peer.capabilities = Set(Self.localCapabilities)
        }
        peers.append(peer)
        if restored {
            reply(.hello(localHello), to: central)
            router?.session(self, didBecomeReadyWith: central)
        }
    }

    func peripheralService(_ service: PeripheralService, didUnsubscribe central: UUID) {
        reassemblers[central] = nil
        peers.removeAll { $0.id == central }
        router?.sessionDidLosePeer(self)
    }

    func peripheralService(_ service: PeripheralService, didReceive frame: Data, from central: UUID) {
        var reassembler = reassemblers[central] ?? Reassembler()
        let payload = reassembler.receive(frame)
        reassemblers[central] = reassembler
        guard let payload else { return }
        do {
            handle(try Envelope(serializedData: payload), from: central)
        } catch {
            log.error("dropped undecodable message: \(String(describing: error))")
        }
    }
}
