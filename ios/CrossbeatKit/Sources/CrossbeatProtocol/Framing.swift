import Foundation

/// One GATT frame (docs/protocolo.md, "Framing"):
/// `ver (1) | flags (1) | msg_id (u16 LE) | idx (1) | total (1) | payload`.
public struct Frame: Sendable, Equatable {
    public var version: UInt8
    public var flags: UInt8
    public var messageId: UInt16
    public var index: UInt8
    public var total: UInt8
    public var payload: Data

    public init(version: UInt8 = CrossbeatProtocolInfo.framingVersion, flags: UInt8 = 0, messageId: UInt16, index: UInt8, total: UInt8, payload: Data) {
        self.version = version
        self.flags = flags
        self.messageId = messageId
        self.index = index
        self.total = total
        self.payload = payload
    }

    public var encoded: Data {
        var data = Data(capacity: Framing.headerSize + payload.count)
        data.append(version)
        data.append(flags)
        data.append(UInt8(truncatingIfNeeded: messageId))
        data.append(UInt8(truncatingIfNeeded: messageId >> 8))
        data.append(index)
        data.append(total)
        data.append(payload)
        return data
    }
}

public enum FramingError: Error, Equatable, Sendable {
    case chunkSizeTooSmall
    /// The message needs more than 255 chunks; the sender must split it into several messages.
    case messageTooLarge
}

public enum Framing {
    public static let headerSize = 6
    public static let maxChunks = 255

    /// Longest value of a GATT attribute; a frame is never longer than this.
    public static let maxAttributeLength = 512

    /// Chunk size for a given ATT MTU: `ATT_MTU - 3 (ATT header) - 6 (frame header)`, with the
    /// frame capped at `maxAttributeLength`.
    public static func chunkSize(attMtu: Int) -> Int { min(attMtu - 3, maxAttributeLength) - headerSize }

    /// Chunk size on iOS: `CBCentral.maximumUpdateValueLength - 6`.
    public static func chunkSize(maximumUpdateValueLength: Int) -> Int { maximumUpdateValueLength - headerSize }

    /// Largest payload that fits in one message with this chunk size.
    public static func maxPayloadSize(chunkSize: Int) -> Int { max(0, chunkSize) * maxChunks }

    /// Splits a serialized Envelope into encoded frames.
    public static func split(_ payload: Data, messageId: UInt16, chunkSize: Int, flags: UInt8 = 0) throws -> [Data] {
        guard chunkSize > 0 else { throw FramingError.chunkSizeTooSmall }
        let bytes = [UInt8](payload)
        let count = max(1, (bytes.count + chunkSize - 1) / chunkSize)
        guard count <= maxChunks else { throw FramingError.messageTooLarge }
        return (0..<count).map { index in
            let start = index * chunkSize
            let end = min(start + chunkSize, bytes.count)
            return Frame(
                flags: flags, messageId: messageId, index: UInt8(index), total: UInt8(count),
                payload: Data(bytes[start..<end])
            ).encoded
        }
    }

    /// Parses a frame. Returns `nil` for frames that are too short, have an unknown `ver`
    /// or an inconsistent `idx`/`total`; the receiver drops them.
    public static func parse(_ data: Data) -> Frame? {
        let bytes = [UInt8](data)
        guard bytes.count >= headerSize, bytes[0] == CrossbeatProtocolInfo.framingVersion else { return nil }
        let total = bytes[5]
        let index = bytes[4]
        guard total >= 1, index < total else { return nil }
        return Frame(
            version: bytes[0],
            flags: bytes[1],  // reserved in v1: ignored
            messageId: UInt16(bytes[2]) | UInt16(bytes[3]) << 8,
            index: index,
            total: total,
            payload: Data(bytes[headerSize...])
        )
    }
}

/// Rolling `msg_id` per sender (0...65535, wraps around).
public struct MessageIdGenerator: Sendable {
    private var nextId: UInt16

    public init(start: UInt16 = 0) { nextId = start }

    public mutating func next() -> UInt16 {
        defer { nextId &+= 1 }
        return nextId
    }
}

/// Reassembles frames into payloads (docs/protocolo.md):
/// - chunks may arrive out of order;
/// - an incomplete reassembly is dropped after `timeout` (10 s) without a new chunk;
/// - an `idx = 0` for a `msg_id` whose reassembly already holds chunk 0 (or has another `total`)
///   starts the message over. A first `idx = 0` that arrives after later chunks is just an
///   out-of-order chunk and joins them.
public struct Reassembler: Sendable {
    public static let defaultTimeout: TimeInterval = 10

    private struct Partial: Sendable {
        var total: UInt8
        var chunks: [UInt8: Data]
        var lastUpdate: Date
    }

    public let timeout: TimeInterval
    private var partials: [UInt16: Partial] = [:]

    public init(timeout: TimeInterval = Reassembler.defaultTimeout) {
        self.timeout = timeout
    }

    /// Number of messages being reassembled.
    public var pendingCount: Int { partials.count }

    /// Feeds one raw frame. Returns the complete payload when the last missing chunk arrives.
    public mutating func receive(_ data: Data, now: Date = Date()) -> Data? {
        guard let frame = Framing.parse(data) else { return nil }
        return receive(frame, now: now)
    }

    public mutating func receive(_ frame: Frame, now: Date = Date()) -> Data? {
        purgeExpired(now: now)
        if frame.total == 1 {
            partials[frame.messageId] = nil
            return frame.payload
        }
        var partial = partials[frame.messageId] ?? Partial(total: frame.total, chunks: [:], lastUpdate: now)
        let restart = frame.total != partial.total || (frame.index == 0 && partial.chunks[0] != nil)
        if restart {
            partial = Partial(total: frame.total, chunks: [:], lastUpdate: now)
        }
        partial.chunks[frame.index] = frame.payload
        partial.lastUpdate = now
        if partial.chunks.count == Int(partial.total) {
            partials[frame.messageId] = nil
            var payload = Data()
            for index in 0..<partial.total { payload.append(partial.chunks[index]!) }
            return payload
        }
        partials[frame.messageId] = partial
        return nil
    }

    /// Drops reassemblies that got no chunk for longer than `timeout`.
    public mutating func purgeExpired(now: Date = Date()) {
        partials = partials.filter { now.timeIntervalSince($0.value.lastUpdate) <= timeout }
    }

    public mutating func reset() {
        partials.removeAll()
    }
}
