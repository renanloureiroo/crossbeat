import Foundation

/// Versions shared by every Crossbeat implementation (docs/protocolo.md).
public enum CrossbeatProtocolInfo {
    public static let framingVersion: UInt8 = 1
    public static let protocolVersion: UInt32 = 1
    public static let supportedVersions: [UInt32] = [1]
}

/// Protobuf wire types. Groups (3, 4) are deprecated but still skipped when unknown.
public enum WireType: UInt8, Sendable {
    case varint = 0
    case fixed64 = 1
    case lengthDelimited = 2
    case startGroup = 3
    case endGroup = 4
    case fixed32 = 5
}

public enum ProtoDecodingError: Error, Equatable, Sendable {
    case truncated
    case malformedVarint
    case invalidFieldNumber
    case invalidWireType(UInt8)
    case unmatchedEndGroup
    case invalidUTF8
    case nestingTooDeep
}

/// A message of the v1 contract, written by hand (ADR 0006).
public protocol ProtoMessage: Sendable, Equatable {
    init()
    /// Writes the fields in field-number order, omitting proto3 defaults.
    func encode(to writer: inout ProtoWriter)
    /// Decodes one known field. Returns `false` for an unknown field (or a known field with an
    /// unexpected wire type), which the caller then skips.
    mutating func decodeField(_ field: Int, _ wireType: WireType, _ reader: inout ProtoReader) throws -> Bool
}

extension ProtoMessage {
    public func serializedBytes() -> [UInt8] {
        var writer = ProtoWriter()
        encode(to: &writer)
        return writer.bytes
    }

    public func serializedData() -> Data {
        Data(serializedBytes())
    }

    public init(serializedBytes bytes: [UInt8]) throws {
        var reader = ProtoReader(bytes)
        try self.init(from: &reader)
    }

    public init(serializedData data: Data) throws {
        try self.init(serializedBytes: [UInt8](data))
    }

    init(from reader: inout ProtoReader) throws {
        self.init()
        while let (field, wireType) = try reader.readTag() {
            if try !decodeField(field, wireType, &reader) {
                try reader.skip(wireType, field: field)
            }
        }
    }
}

/// A proto3 enum that keeps values it does not know as a raw number.
public protocol ProtoEnum: Sendable, Hashable {
    init(rawValue: Int32)
    var rawValue: Int32 { get }
}

// MARK: - Writer

public struct ProtoWriter: Sendable {
    public private(set) var bytes: [UInt8] = []

    public init() {}

    public mutating func writeVarint(_ value: UInt64) {
        var v = value
        while v >= 0x80 {
            bytes.append(UInt8(truncatingIfNeeded: v) | 0x80)
            v >>= 7
        }
        bytes.append(UInt8(v))
    }

    public mutating func writeTag(_ field: Int, _ wireType: WireType) {
        writeVarint(UInt64(field) << 3 | UInt64(wireType.rawValue))
    }

    public mutating func writeFixed64(_ value: UInt64) {
        for shift in stride(from: 0, to: 64, by: 8) {
            bytes.append(UInt8(truncatingIfNeeded: value >> UInt64(shift)))
        }
    }

    public mutating func writeLengthDelimited(_ field: Int, _ payload: [UInt8]) {
        writeTag(field, .lengthDelimited)
        writeVarint(UInt64(payload.count))
        bytes.append(contentsOf: payload)
    }

    // Singular fields: proto3 omits the default value.

    public mutating func writeUInt32(_ field: Int, _ value: UInt32) {
        guard value != 0 else { return }
        writeTag(field, .varint)
        writeVarint(UInt64(value))
    }

    public mutating func writeInt64(_ field: Int, _ value: Int64) {
        guard value != 0 else { return }
        writeTag(field, .varint)
        writeVarint(UInt64(bitPattern: value))  // negative values take 10 bytes
    }

    public mutating func writeBool(_ field: Int, _ value: Bool) {
        guard value else { return }
        writeTag(field, .varint)
        writeVarint(1)
    }

    public mutating func writeEnum<E: ProtoEnum>(_ field: Int, _ value: E) {
        guard value.rawValue != 0 else { return }
        writeTag(field, .varint)
        writeVarint(UInt64(bitPattern: Int64(value.rawValue)))  // int32 is sign-extended
    }

    public mutating func writeDouble(_ field: Int, _ value: Double) {
        guard value.bitPattern != 0 else { return }
        writeTag(field, .fixed64)
        writeFixed64(value.bitPattern)
    }

    public mutating func writeString(_ field: Int, _ value: String) {
        guard !value.isEmpty else { return }
        writeLengthDelimited(field, Array(value.utf8))
    }

    public mutating func writeBytes(_ field: Int, _ value: Data) {
        guard !value.isEmpty else { return }
        writeLengthDelimited(field, [UInt8](value))
    }

    /// Writes a sub-message. A oneof member is always written, even when empty.
    public mutating func writeMessage<M: ProtoMessage>(_ field: Int, _ message: M) {
        writeLengthDelimited(field, message.serializedBytes())
    }

    // Repeated fields: scalars are written packed.

    public mutating func writePackedUInt32(_ field: Int, _ values: [UInt32]) {
        guard !values.isEmpty else { return }
        var inner = ProtoWriter()
        for v in values { inner.writeVarint(UInt64(v)) }
        writeLengthDelimited(field, inner.bytes)
    }

    public mutating func writePackedEnum<E: ProtoEnum>(_ field: Int, _ values: [E]) {
        guard !values.isEmpty else { return }
        var inner = ProtoWriter()
        for v in values { inner.writeVarint(UInt64(bitPattern: Int64(v.rawValue))) }
        writeLengthDelimited(field, inner.bytes)
    }

    public mutating func writeRepeatedString(_ field: Int, _ values: [String]) {
        for v in values { writeLengthDelimited(field, Array(v.utf8)) }
    }

    public mutating func writeRepeatedMessage<M: ProtoMessage>(_ field: Int, _ values: [M]) {
        for v in values { writeMessage(field, v) }
    }
}

// MARK: - Reader

public struct ProtoReader: Sendable {
    static let maxDepth = 64

    private let bytes: [UInt8]
    private var position: Int
    private let end: Int
    private let depth: Int

    public init(_ bytes: [UInt8]) {
        self.init(bytes: bytes, range: 0..<bytes.count, depth: 0)
    }

    private init(bytes: [UInt8], range: Range<Int>, depth: Int) {
        self.bytes = bytes
        self.position = range.lowerBound
        self.end = range.upperBound
        self.depth = depth
    }

    public var isAtEnd: Bool { position >= end }

    /// Returns `nil` at the end of the message.
    public mutating func readTag() throws -> (Int, WireType)? {
        guard !isAtEnd else { return nil }
        let key = try readVarint()
        guard let wireType = WireType(rawValue: UInt8(key & 0x7)) else {
            throw ProtoDecodingError.invalidWireType(UInt8(key & 0x7))
        }
        let field = key >> 3
        guard field >= 1, field <= 0x1FFF_FFFF else { throw ProtoDecodingError.invalidFieldNumber }
        return (Int(field), wireType)
    }

    public mutating func readVarint() throws -> UInt64 {
        var result: UInt64 = 0
        var shift: UInt64 = 0
        for index in 0..<10 {
            guard position < end else { throw ProtoDecodingError.truncated }
            let byte = bytes[position]
            position += 1
            if index == 9 && byte > 1 { throw ProtoDecodingError.malformedVarint }
            result |= UInt64(byte & 0x7F) << shift
            if byte & 0x80 == 0 { return result }
            shift += 7
        }
        throw ProtoDecodingError.malformedVarint
    }

    public mutating func readFixed64() throws -> UInt64 {
        guard end - position >= 8 else { throw ProtoDecodingError.truncated }
        var value: UInt64 = 0
        for i in 0..<8 { value |= UInt64(bytes[position + i]) << UInt64(8 * i) }
        position += 8
        return value
    }

    public mutating func readFixed32() throws -> UInt32 {
        guard end - position >= 4 else { throw ProtoDecodingError.truncated }
        var value: UInt32 = 0
        for i in 0..<4 { value |= UInt32(bytes[position + i]) << UInt32(8 * i) }
        position += 4
        return value
    }

    private mutating func readLengthDelimitedRange() throws -> Range<Int> {
        let length = try readVarint()
        guard length <= UInt64(end - position) else { throw ProtoDecodingError.truncated }
        let range = position..<(position + Int(length))
        position = range.upperBound
        return range
    }

    // Typed reads.

    public mutating func readUInt32() throws -> UInt32 { UInt32(truncatingIfNeeded: try readVarint()) }
    public mutating func readInt64() throws -> Int64 { Int64(bitPattern: try readVarint()) }
    public mutating func readBool() throws -> Bool { try readVarint() != 0 }
    public mutating func readDouble() throws -> Double { Double(bitPattern: try readFixed64()) }

    public mutating func readEnum<E: ProtoEnum>() throws -> E {
        E(rawValue: Int32(truncatingIfNeeded: try readVarint()))
    }

    public mutating func readString() throws -> String {
        let range = try readLengthDelimitedRange()
        guard let string = String(bytes: bytes[range], encoding: .utf8) else {
            throw ProtoDecodingError.invalidUTF8
        }
        return string
    }

    public mutating func readBytes() throws -> Data {
        Data(bytes[try readLengthDelimitedRange()])
    }

    public mutating func readMessage<M: ProtoMessage>() throws -> M {
        let range = try readLengthDelimitedRange()
        guard depth < Self.maxDepth else { throw ProtoDecodingError.nestingTooDeep }
        var sub = ProtoReader(bytes: bytes, range: range, depth: depth + 1)
        return try M(from: &sub)
    }

    /// Repeated uint32 in packed (length-delimited) or unpacked (varint) form.
    public mutating func appendUInt32(_ wireType: WireType, to values: inout [UInt32]) throws {
        try appendVarints(wireType) { values.append(UInt32(truncatingIfNeeded: $0)) }
    }

    /// Repeated enum in packed or unpacked form.
    public mutating func appendEnum<E: ProtoEnum>(_ wireType: WireType, to values: inout [E]) throws {
        try appendVarints(wireType) { values.append(E(rawValue: Int32(truncatingIfNeeded: $0))) }
    }

    private mutating func appendVarints(_ wireType: WireType, _ append: (UInt64) -> Void) throws {
        if wireType == .lengthDelimited {
            let range = try readLengthDelimitedRange()
            var packed = ProtoReader(bytes: bytes, range: range, depth: depth)
            while !packed.isAtEnd { append(try packed.readVarint()) }
        } else {
            append(try readVarint())
        }
    }

    /// Skips the value of an unknown field of any wire type.
    public mutating func skip(_ wireType: WireType, field: Int) throws {
        switch wireType {
        case .varint: _ = try readVarint()
        case .fixed64: _ = try readFixed64()
        case .fixed32: _ = try readFixed32()
        case .lengthDelimited: _ = try readLengthDelimitedRange()
        case .startGroup:
            guard depth < Self.maxDepth else { throw ProtoDecodingError.nestingTooDeep }
            var nested = ProtoReader(bytes: bytes, range: position..<end, depth: depth + 1)
            while true {
                guard let (innerField, innerType) = try nested.readTag() else { throw ProtoDecodingError.truncated }
                if innerType == .endGroup {
                    guard innerField == field else { throw ProtoDecodingError.unmatchedEndGroup }
                    break
                }
                try nested.skip(innerType, field: innerField)
            }
            position = nested.position
        case .endGroup:
            throw ProtoDecodingError.unmatchedEndGroup
        }
    }
}
