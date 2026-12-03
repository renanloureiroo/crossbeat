import Foundation
import Testing
@testable import CrossbeatProtocol

@Suite("Vectors: messages")
struct MessageVectorTests {
    @Test("every message vector is present")
    func allVectorsLoaded() {
        #expect(Vectors.messages.count == 15)
        #expect(Vectors.messages.map(\.name).contains("camera_preview_on"))
        #expect(Vectors.messages.map(\.name).contains("camera_preview"))
        #expect(Vectors.framing.count == 2)
        #expect(Vectors.root["framing_version"] as? Int == Int(CrossbeatProtocolInfo.framingVersion))
    }

    @Test("decode hex gives the expected values", arguments: Vectors.messages)
    func decode(_ vector: Vectors.MessageVector) throws {
        let decoded = try Envelope(serializedData: Data(hex: vector.hex))
        #expect(decoded == Vectors.expectedEnvelope(vector.value))
        #expect(decoded.body != nil)
    }

    @Test("encode values gives the exact hex", arguments: Vectors.messages)
    func encode(_ vector: Vectors.MessageVector) {
        let encoded = Vectors.expectedEnvelope(vector.value).serializedData()
        #expect(encoded.hex == vector.hex)
    }
}

@Suite("Camera preview")
struct CameraPreviewCodecTests {
    /// The two vectors of the live preview, byte for byte, without going through the JSON values.
    @Test func previewOnCommandMatchesVector() throws {
        let hex = "0801c202020805"
        let envelope = Envelope(protocolVersion: 1, body: .cameraCommand(CameraCommand(action: .previewOn)))
        #expect(envelope.serializedData().hex == hex)
        #expect(try Envelope(serializedData: Data(hex: hex)) == envelope)
        #expect(Vectors.messages.first { $0.name == "camera_preview_on" }?.hex == hex)
    }

    @Test func previewFrameMatchesVector() throws {
        let hex = "0801d202080a04ffd8ffd91007"
        let envelope = Envelope(protocolVersion: 1, body: .cameraPreview(CameraPreview(jpeg: Data(hex: "ffd8ffd9"), sequence: 7)))
        #expect(envelope.serializedData().hex == hex)
        #expect(try Envelope(serializedData: Data(hex: hex)) == envelope)
        #expect(Vectors.messages.first { $0.name == "camera_preview" }?.hex == hex)
    }

    @Test func previewActionsKeepTheirNumbers() {
        #expect(CameraAction.previewOn.rawValue == 5)
        #expect(CameraAction.previewOff.rawValue == 6)
        #expect(CameraAction(rawValue: 5) == .previewOn)
        #expect(CameraAction(rawValue: 6) == .previewOff)
        #expect(CameraAction(rawValue: 7) == .unrecognized(7))
    }

    @Test func emptyPreviewIsOmittedAndLimitsMatchTheProtocol() {
        #expect(CameraPreview().serializedBytes().isEmpty)
        #expect(CameraPreview.maxSide == 240)
        #expect(CameraPreview.maxBytes == 5 * 1024)
    }
}

@Suite("Wire format")
struct WireFormatTests {
    @Test func negativeInt64TakesTenBytes() throws {
        let sample = HealthSample(syncId: "x", startEpochMs: -1, endEpochMs: -1_764_230_400_000)
        let bytes = sample.serializedBytes()
        // field 4 varint, then ten bytes for -1
        #expect(Data(bytes).hex.contains("20ffffffffffffffffff01"))
        let decoded = try HealthSample(serializedBytes: bytes)
        #expect(decoded == sample)
    }

    @Test func negativeEnumIsSignExtendedAndPreserved() throws {
        let command = CameraCommand(action: CameraAction(rawValue: -2))
        let bytes = command.serializedBytes()
        #expect(bytes.count == 11)
        let decoded = try CameraCommand(serializedBytes: bytes)
        #expect(decoded.action == .unrecognized(-2))
    }

    @Test func unknownEnumValueSurvivesRoundTrip() throws {
        let hello = Hello(appVersion: "2", supportedVersions: [1, 2], capabilities: [.health, Capability(rawValue: 42)])
        let decoded = try Hello(serializedBytes: hello.serializedBytes())
        #expect(decoded.capabilities == [.health, .unrecognized(42)])
        #expect(decoded.capabilities[1].rawValue == 42)
        #expect(decoded == hello)
    }

    @Test func decodesUnpackedRepeatedScalars() throws {
        // supported_versions 1 and 2 unpacked (tag 0x10), capabilities 1 and 3 unpacked (tag 0x18)
        let decoded = try Hello(serializedData: Data(hex: "1001100218011803"))
        #expect(decoded.supportedVersions == [1, 2])
        #expect(decoded.capabilities == [.health, .camera])
        // a packed run after unpacked values appends to them
        let mixed = try Hello(serializedData: Data(hex: "18011a0103120204051001"))
        #expect(mixed.capabilities == [.health, .camera])
        #expect(mixed.supportedVersions == [4, 5, 1])
    }

    @Test func encodesRepeatedScalarsPacked() {
        let hello = Hello(appVersion: "", supportedVersions: [1, 300], capabilities: [.findDevice])
        #expect(hello.serializedData().hex == "120301ac021a0102")
    }

    @Test func skipsUnknownFieldsOfEveryWireType() throws {
        let known = Data(hex: "08571001")  // battery 87, charging
        let unknown = Data(hex:
            "f807960a"                       // field 127 varint
            + "f9070102030405060708"         // field 127 fixed64
            + "fa0703616263"                 // field 127 length-delimited
            + "fd0701020304"                 // field 127 fixed32
            + "fb07" + "0801" + "fa0700" + "fc07"  // field 127 group with nested fields
        )
        var data = unknown
        data.append(known)
        data.append(unknown)
        let decoded = try DeviceStatus(serializedData: data)
        #expect(decoded == DeviceStatus(batteryPercent: 87, charging: true))
    }

    @Test func knownFieldWithUnexpectedWireTypeIsSkipped() throws {
        // field 1 as fixed32 instead of varint, then the real value
        let decoded = try DeviceStatus(serializedData: Data(hex: "0d010000000832"))
        #expect(decoded.batteryPercent == 50)
    }

    @Test func unknownBodyDecodesAsNil() throws {
        // protocol_version 1 + field 99 (a future body) with one byte
        let envelope = try Envelope(serializedData: Data(hex: "08019a060100"))
        #expect(envelope.protocolVersion == 1)
        #expect(envelope.body == nil)
    }

    @Test func emptySubMessageInOneofIsEncoded() {
        let envelope = Envelope(body: .contactsRequest(ContactsRequest()))
        #expect(envelope.serializedData().hex == "0801920300")
        #expect(Envelope(body: .findDevice(FindDevice(ring: false))).serializedData().hex == "0801f20100")
    }

    @Test func defaultsAreOmitted() {
        #expect(HealthSample().serializedBytes().isEmpty)
        #expect(Workout().serializedBytes().isEmpty)
        #expect(CameraState().serializedBytes().isEmpty)
        #expect(Hello().serializedBytes().isEmpty)
        #expect(Envelope().serializedBytes().isEmpty)
    }

    @Test func lastValueWinsForSingularFields() throws {
        let decoded = try DeviceStatus(serializedData: Data(hex: "080a0814"))
        #expect(decoded.batteryPercent == 20)
    }

    @Test(arguments: [
        ("08", ProtoDecodingError.truncated),
        ("0a05616263", .truncated),
        ("31010203", .truncated),
        ("0880808080808080808080", .malformedVarint),
        ("0f", .invalidWireType(7)),
        ("0001", .invalidFieldNumber),
        ("0c", .unmatchedEndGroup),
        ("fb070801", .truncated),
        ("fb07fc0f", .unmatchedEndGroup),
    ])
    func malformedInputThrows(hex: String, error: ProtoDecodingError) {
        #expect(throws: error) { try DeviceStatus(serializedData: Data(hex: hex)) }
    }

    @Test func invalidUTF8Throws() {
        #expect(throws: ProtoDecodingError.invalidUTF8) { try AppInfo(serializedData: Data(hex: "0a02c328")) }
    }

    @Test func doubleValuesRoundTrip() throws {
        let workout = Workout(syncId: "w", activeCaloriesKcal: 0.1, distanceM: -0.0)
        let decoded = try Workout(serializedBytes: workout.serializedBytes())
        #expect(decoded.activeCaloriesKcal == 0.1)
        #expect(decoded.distanceM.sign == .minus)
    }
}
