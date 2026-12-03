/// Every frame payload on the Crossbeat GATT service carries exactly one Envelope.
public struct Envelope: ProtoMessage {
    /// The `body` oneof. A body type this version does not know decodes as `nil`.
    public enum Body: Sendable, Equatable {
        case hello(Hello)
        case deviceStatus(DeviceStatus)
        case healthBatch(HealthBatch)
        case healthAck(HealthAck)
        case findDevice(FindDevice)
        case cameraCommand(CameraCommand)
        case cameraState(CameraState)
        case cameraPreview(CameraPreview)
        case contactsRequest(ContactsRequest)
        case contactsList(ContactsList)
        case callContact(CallContact)
        case appCatalog(AppCatalog)
        case notificationFilter(NotificationFilter)
    }

    public var protocolVersion: UInt32
    public var body: Body?

    public init() {
        self.protocolVersion = 0
        self.body = nil
    }

    public init(protocolVersion: UInt32 = CrossbeatProtocolInfo.protocolVersion, body: Body?) {
        self.protocolVersion = protocolVersion
        self.body = body
    }

    public func encode(to w: inout ProtoWriter) {
        w.writeUInt32(1, protocolVersion)
        switch body {
        case nil: break
        case .hello(let m): w.writeMessage(10, m)
        case .deviceStatus(let m): w.writeMessage(11, m)
        case .healthBatch(let m): w.writeMessage(20, m)
        case .healthAck(let m): w.writeMessage(21, m)
        case .findDevice(let m): w.writeMessage(30, m)
        case .cameraCommand(let m): w.writeMessage(40, m)
        case .cameraState(let m): w.writeMessage(41, m)
        case .cameraPreview(let m): w.writeMessage(42, m)
        case .contactsRequest(let m): w.writeMessage(50, m)
        case .contactsList(let m): w.writeMessage(51, m)
        case .callContact(let m): w.writeMessage(52, m)
        case .appCatalog(let m): w.writeMessage(60, m)
        case .notificationFilter(let m): w.writeMessage(61, m)
        }
    }

    public mutating func decodeField(_ field: Int, _ wt: WireType, _ r: inout ProtoReader) throws -> Bool {
        switch (field, wt) {
        case (1, .varint): protocolVersion = try r.readUInt32()
        case (10, .lengthDelimited): body = .hello(try r.readMessage())
        case (11, .lengthDelimited): body = .deviceStatus(try r.readMessage())
        case (20, .lengthDelimited): body = .healthBatch(try r.readMessage())
        case (21, .lengthDelimited): body = .healthAck(try r.readMessage())
        case (30, .lengthDelimited): body = .findDevice(try r.readMessage())
        case (40, .lengthDelimited): body = .cameraCommand(try r.readMessage())
        case (41, .lengthDelimited): body = .cameraState(try r.readMessage())
        case (42, .lengthDelimited): body = .cameraPreview(try r.readMessage())
        case (50, .lengthDelimited): body = .contactsRequest(try r.readMessage())
        case (51, .lengthDelimited): body = .contactsList(try r.readMessage())
        case (52, .lengthDelimited): body = .callContact(try r.readMessage())
        case (60, .lengthDelimited): body = .appCatalog(try r.readMessage())
        case (61, .lengthDelimited): body = .notificationFilter(try r.readMessage())
        default: return false
        }
        return true
    }
}
