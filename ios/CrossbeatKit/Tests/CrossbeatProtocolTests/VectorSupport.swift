import Foundation
import Testing
@testable import CrossbeatProtocol

/// Loads protocol/testvectors/vectors.json and turns its JSON values into the expected messages,
/// independently of the codec under test.
enum Vectors {
    struct MessageVector: @unchecked Sendable, CustomTestStringConvertible {
        let name: String
        let value: [String: Any]
        let hex: String
        var testDescription: String { name }
    }

    struct FramingVector: Sendable, CustomTestStringConvertible {
        let name: String
        let attMtu: Int
        let messageId: UInt16
        let flags: UInt8
        let payloadHex: String
        let framesHex: [String]
        var testDescription: String { name }
    }

    nonisolated(unsafe) static let root: [String: Any] = {
        let url = Bundle.module.url(forResource: "vectors", withExtension: "json")!
        let data = try! Data(contentsOf: url)
        return try! JSONSerialization.jsonObject(with: data) as! [String: Any]
    }()

    static let messages: [MessageVector] = (root["messages"] as! [[String: Any]]).map {
        MessageVector(name: $0["name"] as! String, value: $0["value"] as! [String: Any], hex: $0["hex"] as! String)
    }

    static let framing: [FramingVector] = (root["framing"] as! [[String: Any]]).map {
        FramingVector(
            name: $0["name"] as! String,
            attMtu: $0["att_mtu"] as! Int,
            messageId: UInt16($0["msg_id"] as! Int),
            flags: UInt8($0["flags"] as! Int),
            payloadHex: $0["payload_hex"] as! String,
            framesHex: $0["frames_hex"] as! [String]
        )
    }

    // Enum numbers copied from protocol/proto/crossbeat/v1/envelope.proto.
    static let enumNumbers: [String: Int32] = [
        "CAPABILITY_UNSPECIFIED": 0, "CAPABILITY_HEALTH": 1, "CAPABILITY_FIND_DEVICE": 2,
        "CAPABILITY_CAMERA": 3, "CAPABILITY_CONTACTS": 4, "CAPABILITY_NOTIFICATION_FILTER": 5,
        "HEALTH_TYPE_UNSPECIFIED": 0, "HEALTH_TYPE_HEART_RATE": 1, "HEALTH_TYPE_STEPS": 2,
        "HEALTH_TYPE_ACTIVE_CALORIES": 3, "HEALTH_TYPE_DISTANCE": 4, "HEALTH_TYPE_FLOORS": 5,
        "HEALTH_TYPE_SLEEP_STAGE": 6, "HEALTH_TYPE_SPO2": 7,
        "SOURCE_UNSPECIFIED": 0, "SOURCE_WATCH_HEALTH_SERVICES": 1, "SOURCE_SAMSUNG_HEALTH": 2,
        "WORKOUT_TYPE_UNSPECIFIED": 0, "WORKOUT_TYPE_WALKING": 1, "WORKOUT_TYPE_RUNNING": 2,
        "WORKOUT_TYPE_CYCLING": 3, "WORKOUT_TYPE_SWIMMING": 4, "WORKOUT_TYPE_STRENGTH": 5,
        "WORKOUT_TYPE_YOGA": 6, "WORKOUT_TYPE_HIKING": 7, "WORKOUT_TYPE_ELLIPTICAL": 8, "WORKOUT_TYPE_ROWING": 9,
        "CAMERA_ACTION_UNSPECIFIED": 0, "CAMERA_ACTION_OPEN": 1, "CAMERA_ACTION_CAPTURE": 2,
        "CAMERA_ACTION_SWITCH": 3, "CAMERA_ACTION_CLOSE": 4,
        "CAMERA_ACTION_PREVIEW_ON": 5, "CAMERA_ACTION_PREVIEW_OFF": 6,
        "CAMERA_RESULT_UNSPECIFIED": 0, "CAMERA_RESULT_SAVED": 1, "CAMERA_RESULT_FAILED": 2,
        "CAMERA_RESULT_NOT_AUTHORIZED": 3, "CAMERA_RESULT_APP_NOT_ACTIVE": 4,
    ]

    static func expectedEnvelope(_ value: [String: Any]) -> Envelope {
        var envelope = Envelope(protocolVersion: u32(value["protocol_version"]), body: nil)
        let bodyKeys = value.keys.filter { $0 != "protocol_version" }
        precondition(bodyKeys.count == 1, "one body per vector")
        let key = bodyKeys[0]
        let m = value[key] as! [String: Any]
        switch key {
        case "hello":
            envelope.body = .hello(Hello(
                appVersion: str(m["app_version"]),
                supportedVersions: (m["supported_versions"] as? [Int] ?? []).map(UInt32.init),
                capabilities: (m["capabilities"] as? [String] ?? []).map { Capability(rawValue: enumNumbers[$0]!) },
                deviceName: str(m["device_name"])
            ))
        case "device_status":
            envelope.body = .deviceStatus(DeviceStatus(batteryPercent: u32(m["battery_percent"]), charging: bool(m["charging"])))
        case "health_batch":
            envelope.body = .healthBatch(HealthBatch(
                samples: (m["samples"] as? [[String: Any]] ?? []).map { s in
                    HealthSample(
                        syncId: str(s["sync_id"]), syncVersion: u32(s["sync_version"]),
                        type: HealthType(rawValue: enumValue(s["type"])),
                        startEpochMs: i64(s["start_epoch_ms"]), endEpochMs: i64(s["end_epoch_ms"]),
                        value: dbl(s["value"]), unit: str(s["unit"]), source: Source(rawValue: enumValue(s["source"]))
                    )
                },
                workouts: (m["workouts"] as? [[String: Any]] ?? []).map { w in
                    Workout(
                        syncId: str(w["sync_id"]), syncVersion: u32(w["sync_version"]),
                        type: WorkoutType(rawValue: enumValue(w["type"])),
                        startEpochMs: i64(w["start_epoch_ms"]), endEpochMs: i64(w["end_epoch_ms"]),
                        activeCaloriesKcal: dbl(w["active_calories_kcal"]), distanceM: dbl(w["distance_m"]),
                        source: Source(rawValue: enumValue(w["source"]))
                    )
                }
            ))
        case "health_ack":
            envelope.body = .healthAck(HealthAck(syncIds: m["sync_ids"] as? [String] ?? []))
        case "find_device":
            envelope.body = .findDevice(FindDevice(ring: bool(m["ring"])))
        case "camera_command":
            envelope.body = .cameraCommand(CameraCommand(
                action: CameraAction(rawValue: enumValue(m["action"])), timerSeconds: u32(m["timer_seconds"])
            ))
        case "camera_state":
            envelope.body = .cameraState(CameraState(
                ready: bool(m["ready"]), front: bool(m["front"]),
                lastResult: CameraResult(rawValue: enumValue(m["last_result"])),
                thumbnailJpeg: Data(hex: str(m["thumbnail_jpeg_hex"]))
            ))
        case "camera_preview":
            envelope.body = .cameraPreview(CameraPreview(jpeg: Data(hex: str(m["jpeg_hex"])), sequence: u32(m["sequence"])))
        case "contacts_request":
            envelope.body = .contactsRequest(ContactsRequest())
        case "contacts_list":
            envelope.body = .contactsList(ContactsList(
                contacts: (m["contacts"] as? [[String: Any]] ?? []).map { c in
                    Contact(
                        id: str(c["id"]), displayName: str(c["display_name"]),
                        phones: (c["phones"] as? [[String: Any]] ?? []).map {
                            PhoneNumber(label: str($0["label"]), number: str($0["number"]))
                        }
                    )
                },
                last: bool(m["last"])
            ))
        case "call_contact":
            envelope.body = .callContact(CallContact(contactId: str(m["contact_id"]), number: str(m["number"])))
        case "app_catalog":
            envelope.body = .appCatalog(AppCatalog(apps: (m["apps"] as? [[String: Any]] ?? []).map {
                AppInfo(appId: str($0["app_id"]), displayName: str($0["display_name"]), muted: bool($0["muted"]))
            }))
        case "notification_filter":
            envelope.body = .notificationFilter(NotificationFilter(mutedAppIds: m["muted_app_ids"] as? [String] ?? []))
        default:
            fatalError("unknown body \(key)")
        }
        return envelope
    }

    private static func str(_ v: Any?) -> String { v as? String ?? "" }
    private static func bool(_ v: Any?) -> Bool { (v as? Bool) ?? false }
    private static func u32(_ v: Any?) -> UInt32 { UInt32((v as? NSNumber)?.uint32Value ?? 0) }
    private static func i64(_ v: Any?) -> Int64 { (v as? NSNumber)?.int64Value ?? 0 }
    private static func dbl(_ v: Any?) -> Double { (v as? NSNumber)?.doubleValue ?? 0 }
    private static func enumValue(_ v: Any?) -> Int32 {
        guard let name = v as? String else { return 0 }
        return enumNumbers[name]!
    }
}

extension Data {
    init(hex: String) {
        var bytes: [UInt8] = []
        var index = hex.startIndex
        while index < hex.endIndex {
            let next = hex.index(index, offsetBy: 2)
            bytes.append(UInt8(hex[index..<next], radix: 16)!)
            index = next
        }
        self.init(bytes)
    }

    var hex: String { map { String(format: "%02x", $0) }.joined() }
}

