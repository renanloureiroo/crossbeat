import Foundation

/// When to send a new `DeviceStatus` (FR-006 of spec 005): on a change of 5 points or more,
/// or when the charger is plugged in or out.
public enum BatteryReportPolicy {
    public static let threshold: UInt32 = 5

    public static func shouldReport(lastSent: DeviceStatus?, current: DeviceStatus) -> Bool {
        guard let lastSent else { return true }
        if lastSent.charging != current.charging { return true }
        let delta = lastSent.batteryPercent > current.batteryPercent
            ? lastSent.batteryPercent - current.batteryPercent
            : current.batteryPercent - lastSent.batteryPercent
        return delta >= threshold
    }
}

/// Pacing of the live camera preview (docs/protocolo.md, "Câmera"). The preview is best effort:
/// a new frame may be built only when the previous one was fully handed to the link (or given
/// up) and at least `minimumInterval` passed since it was started, which caps the rate at five
/// frames a second. Everything in between is dropped, never queued.
public struct PreviewPacer: Sendable {
    /// Proof that a frame was allowed. Give it back with `finish(_:)`.
    public struct Ticket: Sendable, Equatable {
        fileprivate let id: UInt64
    }

    public static let defaultMinimumInterval: TimeInterval = 0.2

    public let minimumInterval: TimeInterval
    private let clock: @Sendable () -> TimeInterval
    private var lastStart: TimeInterval?
    private var inFlight: UInt64?
    private var nextId: UInt64 = 1

    /// - Parameter clock: a monotonic time in seconds.
    public init(
        minimumInterval: TimeInterval = PreviewPacer.defaultMinimumInterval,
        clock: @escaping @Sendable () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }
    ) {
        self.minimumInterval = minimumInterval
        self.clock = clock
    }

    /// Whether a frame is on its way to the link.
    public var isInFlight: Bool { inFlight != nil }

    /// Asks to build a frame now. Returns `nil` when the frame must be dropped: the previous one
    /// is still in flight, or it started less than `minimumInterval` ago.
    public mutating func begin() -> Ticket? {
        guard inFlight == nil else { return nil }
        let now = clock()
        if let lastStart, now - lastStart < minimumInterval { return nil }
        lastStart = now
        let id = nextId
        nextId += 1
        inFlight = id
        return Ticket(id: id)
    }

    /// The frame of this ticket was fully handed to the link, or given up (it could not be
    /// encoded or the link refused it). A ticket from before a `reset()` is ignored.
    public mutating func finish(_ ticket: Ticket) {
        if inFlight == ticket.id { inFlight = nil }
    }

    /// Forgets the frame in flight and the last start (the preview was turned on or off).
    public mutating func reset() {
        inFlight = nil
        lastStart = nil
    }
}

/// Result of the `Hello` exchange (docs/protocolo.md, "Sessão").
public struct Negotiation: Sendable, Equatable {
    /// Highest protocol version both sides support, or `nil` if there is none.
    public let version: UInt32?
    /// Intersection of both capability lists.
    public let capabilities: Set<Capability>

    public init(local: Hello, remote: Hello) {
        let common = Set(local.supportedVersions).intersection(remote.supportedVersions)
        version = common.max()
        capabilities = Set(local.capabilities).intersection(remote.capabilities).subtracting([.unspecified])
    }
}
