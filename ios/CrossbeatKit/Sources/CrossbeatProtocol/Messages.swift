import Foundation

// Messages of crossbeat.v1, written by hand (ADR 0006). Each `encode` writes the fields in
// field-number order so the bytes match protocol/testvectors/vectors.json exactly.

// MARK: - Handshake and status

public struct Hello: ProtoMessage {
    public var appVersion: String
    public var supportedVersions: [UInt32]
    public var capabilities: [Capability]
    public var deviceName: String

    public init() { self.init(appVersion: "") }

    public init(appVersion: String, supportedVersions: [UInt32] = [], capabilities: [Capability] = [], deviceName: String = "") {
        self.appVersion = appVersion
        self.supportedVersions = supportedVersions
        self.capabilities = capabilities
        self.deviceName = deviceName
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeString(1, appVersion)
        w.writePackedUInt32(2, supportedVersions)
        w.writePackedEnum(3, capabilities)
        w.writeString(4, deviceName)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): appVersion = try r.readString()
        case (2, .varint), (2, .lengthDelimited): try r.appendUInt32(wt, to: &supportedVersions)
        case (3, .varint), (3, .lengthDelimited): try r.appendEnum(wt, to: &capabilities)
        case (4, .lengthDelimited): deviceName = try r.readString()
        default: return false
        }
        return true
    }
}

public struct DeviceStatus: ProtoMessage {
    public var batteryPercent: UInt32
    public var charging: Bool

    public init() { self.init(batteryPercent: 0) }

    public init(batteryPercent: UInt32, charging: Bool = false) {
        self.batteryPercent = batteryPercent
        self.charging = charging
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeUInt32(1, batteryPercent)
        w.writeBool(2, charging)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .varint): batteryPercent = try r.readUInt32()
        case (2, .varint): charging = try r.readBool()
        default: return false
        }
        return true
    }
}

// MARK: - Health

public struct HealthBatch: ProtoMessage {
    public var samples: [HealthSample]
    public var workouts: [Workout]

    public init() { self.init(samples: []) }

    public init(samples: [HealthSample], workouts: [Workout] = []) {
        self.samples = samples
        self.workouts = workouts
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeRepeatedMessage(1, samples)
        w.writeRepeatedMessage(2, workouts)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): samples.append(try r.readMessage())
        case (2, .lengthDelimited): workouts.append(try r.readMessage())
        default: return false
        }
        return true
    }
}

public struct HealthSample: ProtoMessage {
    public var syncId: String
    public var syncVersion: UInt32
    public var type: HealthType
    public var startEpochMs: Int64
    public var endEpochMs: Int64
    /// Canonical unit of the type; for sleep it is the `SleepStage` number.
    public var value: Double
    public var unit: String
    public var source: Source

    public init() { self.init(syncId: "") }

    public init(
        syncId: String, syncVersion: UInt32 = 0, type: HealthType = .unspecified,
        startEpochMs: Int64 = 0, endEpochMs: Int64 = 0, value: Double = 0, unit: String = "",
        source: Source = .unspecified
    ) {
        self.syncId = syncId
        self.syncVersion = syncVersion
        self.type = type
        self.startEpochMs = startEpochMs
        self.endEpochMs = endEpochMs
        self.value = value
        self.unit = unit
        self.source = source
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeString(1, syncId)
        w.writeUInt32(2, syncVersion)
        w.writeEnum(3, type)
        w.writeInt64(4, startEpochMs)
        w.writeInt64(5, endEpochMs)
        w.writeDouble(6, value)
        w.writeString(7, unit)
        w.writeEnum(8, source)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): syncId = try r.readString()
        case (2, .varint): syncVersion = try r.readUInt32()
        case (3, .varint): type = try r.readEnum()
        case (4, .varint): startEpochMs = try r.readInt64()
        case (5, .varint): endEpochMs = try r.readInt64()
        case (6, .fixed64): value = try r.readDouble()
        case (7, .lengthDelimited): unit = try r.readString()
        case (8, .varint): source = try r.readEnum()
        default: return false
        }
        return true
    }
}

public struct Workout: ProtoMessage {
    public var syncId: String
    public var syncVersion: UInt32
    public var type: WorkoutType
    public var startEpochMs: Int64
    public var endEpochMs: Int64
    public var activeCaloriesKcal: Double
    public var distanceM: Double
    public var source: Source

    public init() { self.init(syncId: "") }

    public init(
        syncId: String, syncVersion: UInt32 = 0, type: WorkoutType = .unspecified,
        startEpochMs: Int64 = 0, endEpochMs: Int64 = 0, activeCaloriesKcal: Double = 0,
        distanceM: Double = 0, source: Source = .unspecified
    ) {
        self.syncId = syncId
        self.syncVersion = syncVersion
        self.type = type
        self.startEpochMs = startEpochMs
        self.endEpochMs = endEpochMs
        self.activeCaloriesKcal = activeCaloriesKcal
        self.distanceM = distanceM
        self.source = source
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeString(1, syncId)
        w.writeUInt32(2, syncVersion)
        w.writeEnum(3, type)
        w.writeInt64(4, startEpochMs)
        w.writeInt64(5, endEpochMs)
        w.writeDouble(6, activeCaloriesKcal)
        w.writeDouble(7, distanceM)
        w.writeEnum(8, source)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): syncId = try r.readString()
        case (2, .varint): syncVersion = try r.readUInt32()
        case (3, .varint): type = try r.readEnum()
        case (4, .varint): startEpochMs = try r.readInt64()
        case (5, .varint): endEpochMs = try r.readInt64()
        case (6, .fixed64): activeCaloriesKcal = try r.readDouble()
        case (7, .fixed64): distanceM = try r.readDouble()
        case (8, .varint): source = try r.readEnum()
        default: return false
        }
        return true
    }
}

public struct HealthAck: ProtoMessage {
    public var syncIds: [String]

    public init() { self.init(syncIds: []) }
    public init(syncIds: [String]) { self.syncIds = syncIds }

    public func encode(to w: inout ProtoWriter) {
        w.writeRepeatedString(1, syncIds)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): syncIds.append(try r.readString())
        default: return false
        }
        return true
    }
}

// MARK: - Find device

public struct FindDevice: ProtoMessage {
    public var ring: Bool

    public init() { self.init(ring: false) }
    public init(ring: Bool) { self.ring = ring }

    public func encode(to w: inout ProtoWriter) {
        w.writeBool(1, ring)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .varint): ring = try r.readBool()
        default: return false
        }
        return true
    }
}

// MARK: - Camera

public struct CameraCommand: ProtoMessage {
    public var action: CameraAction
    public var timerSeconds: UInt32

    public init() { self.init(action: .unspecified) }

    public init(action: CameraAction, timerSeconds: UInt32 = 0) {
        self.action = action
        self.timerSeconds = timerSeconds
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeEnum(1, action)
        w.writeUInt32(2, timerSeconds)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .varint): action = try r.readEnum()
        case (2, .varint): timerSeconds = try r.readUInt32()
        default: return false
        }
        return true
    }
}

public struct CameraState: ProtoMessage {
    public var ready: Bool
    public var front: Bool
    public var lastResult: CameraResult
    /// Optional, at most 8 KiB.
    public var thumbnailJpeg: Data

    public static let maxThumbnailBytes = 8 * 1024

    public init() { self.init(ready: false) }

    public init(ready: Bool, front: Bool = false, lastResult: CameraResult = .unspecified, thumbnailJpeg: Data = Data()) {
        self.ready = ready
        self.front = front
        self.lastResult = lastResult
        self.thumbnailJpeg = thumbnailJpeg
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeBool(1, ready)
        w.writeBool(2, front)
        w.writeEnum(3, lastResult)
        w.writeBytes(4, thumbnailJpeg)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .varint): ready = try r.readBool()
        case (2, .varint): front = try r.readBool()
        case (3, .varint): lastResult = try r.readEnum()
        case (4, .lengthDelimited): thumbnailJpeg = try r.readBytes()
        default: return false
        }
        return true
    }
}

/// One live viewfinder frame of the Crossbeat camera (iOS -> watch), sent only between
/// `PREVIEW_ON` and `PREVIEW_OFF`. Best effort: the sender drops frames instead of queueing them.
public struct CameraPreview: ProtoMessage {
    /// Square JPEG, at most `maxSide` pixels a side and `maxBytes` bytes.
    public var jpeg: Data
    /// Increases by one per frame sent; the watch ignores older ones.
    public var sequence: UInt32

    public static let maxSide = 240
    public static let maxBytes = 5 * 1024

    public init() { self.init(jpeg: Data()) }

    public init(jpeg: Data, sequence: UInt32 = 0) {
        self.jpeg = jpeg
        self.sequence = sequence
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeBytes(1, jpeg)
        w.writeUInt32(2, sequence)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): jpeg = try r.readBytes()
        case (2, .varint): sequence = try r.readUInt32()
        default: return false
        }
        return true
    }
}

// MARK: - Contacts

public struct ContactsRequest: ProtoMessage {
    public init() {}

    public func encode(to w: inout ProtoWriter) {}

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        false
    }
}

public struct ContactsList: ProtoMessage {
    public var contacts: [Contact]
    public var last: Bool

    public init() { self.init(contacts: []) }

    public init(contacts: [Contact], last: Bool = false) {
        self.contacts = contacts
        self.last = last
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeRepeatedMessage(1, contacts)
        w.writeBool(2, last)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): contacts.append(try r.readMessage())
        case (2, .varint): last = try r.readBool()
        default: return false
        }
        return true
    }
}

public struct Contact: ProtoMessage {
    public var id: String
    public var displayName: String
    public var phones: [PhoneNumber]

    public init() { self.init(id: "") }

    public init(id: String, displayName: String = "", phones: [PhoneNumber] = []) {
        self.id = id
        self.displayName = displayName
        self.phones = phones
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeString(1, id)
        w.writeString(2, displayName)
        w.writeRepeatedMessage(3, phones)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): id = try r.readString()
        case (2, .lengthDelimited): displayName = try r.readString()
        case (3, .lengthDelimited): phones.append(try r.readMessage())
        default: return false
        }
        return true
    }
}

public struct PhoneNumber: ProtoMessage {
    public var label: String
    public var number: String

    public init() { self.init(label: "", number: "") }

    public init(label: String, number: String) {
        self.label = label
        self.number = number
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeString(1, label)
        w.writeString(2, number)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): label = try r.readString()
        case (2, .lengthDelimited): number = try r.readString()
        default: return false
        }
        return true
    }
}

public struct CallContact: ProtoMessage {
    public var contactId: String
    public var number: String

    public init() { self.init(contactId: "", number: "") }

    public init(contactId: String, number: String) {
        self.contactId = contactId
        self.number = number
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeString(1, contactId)
        w.writeString(2, number)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): contactId = try r.readString()
        case (2, .lengthDelimited): number = try r.readString()
        default: return false
        }
        return true
    }
}

// MARK: - Notification filter

public struct AppCatalog: ProtoMessage {
    public var apps: [AppInfo]

    public init() { self.init(apps: []) }
    public init(apps: [AppInfo]) { self.apps = apps }

    public func encode(to w: inout ProtoWriter) {
        w.writeRepeatedMessage(1, apps)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): apps.append(try r.readMessage())
        default: return false
        }
        return true
    }
}

public struct AppInfo: ProtoMessage {
    public var appId: String
    public var displayName: String
    /// Current state on the watch, which owns the muted list.
    public var muted: Bool

    public init() { self.init(appId: "", displayName: "") }

    public init(appId: String, displayName: String, muted: Bool = false) {
        self.appId = appId
        self.displayName = displayName
        self.muted = muted
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeString(1, appId)
        w.writeString(2, displayName)
        w.writeBool(3, muted)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): appId = try r.readString()
        case (2, .lengthDelimited): displayName = try r.readString()
        case (3, .varint): muted = try r.readBool()
        default: return false
        }
        return true
    }
}

public struct NotificationFilter: ProtoMessage {
    public var mutedAppIds: [String]

    public init() { self.init(mutedAppIds: []) }
    public init(mutedAppIds: [String]) { self.mutedAppIds = mutedAppIds }

    public func encode(to w: inout ProtoWriter) {
        w.writeRepeatedString(1, mutedAppIds)
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .lengthDelimited): mutedAppIds.append(try r.readString())
        default: return false
        }
        return true
    }
}
