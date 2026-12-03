// Enums of crossbeat.v1 (protocol/proto/crossbeat/v1/envelope.proto).
// Values this version does not know are kept in `.unrecognized` so they survive a round trip.

public enum Capability: ProtoEnum {
    case unspecified, health, findDevice, camera, contacts, notificationFilter
    case unrecognized(Int32)

    public init(rawValue: Int32) {
        switch rawValue {
        case 0: self = .unspecified
        case 1: self = .health
        case 2: self = .findDevice
        case 3: self = .camera
        case 4: self = .contacts
        case 5: self = .notificationFilter
        default: self = .unrecognized(rawValue)
        }
    }

    public var rawValue: Int32 {
        switch self {
        case .unspecified: 0
        case .health: 1
        case .findDevice: 2
        case .camera: 3
        case .contacts: 4
        case .notificationFilter: 5
        case .unrecognized(let value): value
        }
    }
}

public enum HealthType: ProtoEnum {
    case unspecified, heartRate, steps, activeCalories, distance, floors, sleepStage, spo2
    case unrecognized(Int32)

    public init(rawValue: Int32) {
        switch rawValue {
        case 0: self = .unspecified
        case 1: self = .heartRate
        case 2: self = .steps
        case 3: self = .activeCalories
        case 4: self = .distance
        case 5: self = .floors
        case 6: self = .sleepStage
        case 7: self = .spo2
        default: self = .unrecognized(rawValue)
        }
    }

    public var rawValue: Int32 {
        switch self {
        case .unspecified: 0
        case .heartRate: 1
        case .steps: 2
        case .activeCalories: 3
        case .distance: 4
        case .floors: 5
        case .sleepStage: 6
        case .spo2: 7
        case .unrecognized(let value): value
        }
    }
}

public enum SleepStage: ProtoEnum {
    case unspecified, awake, light, deep, rem
    case unrecognized(Int32)

    public init(rawValue: Int32) {
        switch rawValue {
        case 0: self = .unspecified
        case 1: self = .awake
        case 2: self = .light
        case 3: self = .deep
        case 4: self = .rem
        default: self = .unrecognized(rawValue)
        }
    }

    public var rawValue: Int32 {
        switch self {
        case .unspecified: 0
        case .awake: 1
        case .light: 2
        case .deep: 3
        case .rem: 4
        case .unrecognized(let value): value
        }
    }
}

public enum Source: ProtoEnum {
    case unspecified, watchHealthServices, samsungHealth
    case unrecognized(Int32)

    public init(rawValue: Int32) {
        switch rawValue {
        case 0: self = .unspecified
        case 1: self = .watchHealthServices
        case 2: self = .samsungHealth
        default: self = .unrecognized(rawValue)
        }
    }

    public var rawValue: Int32 {
        switch self {
        case .unspecified: 0
        case .watchHealthServices: 1
        case .samsungHealth: 2
        case .unrecognized(let value): value
        }
    }
}

public enum WorkoutType: ProtoEnum {
    case unspecified, walking, running, cycling, swimming, strength, yoga, hiking, elliptical, rowing
    case unrecognized(Int32)

    public init(rawValue: Int32) {
        switch rawValue {
        case 0: self = .unspecified
        case 1: self = .walking
        case 2: self = .running
        case 3: self = .cycling
        case 4: self = .swimming
        case 5: self = .strength
        case 6: self = .yoga
        case 7: self = .hiking
        case 8: self = .elliptical
        case 9: self = .rowing
        default: self = .unrecognized(rawValue)
        }
    }

    public var rawValue: Int32 {
        switch self {
        case .unspecified: 0
        case .walking: 1
        case .running: 2
        case .cycling: 3
        case .swimming: 4
        case .strength: 5
        case .yoga: 6
        case .hiking: 7
        case .elliptical: 8
        case .rowing: 9
        case .unrecognized(let value): value
        }
    }
}

public enum CameraAction: ProtoEnum {
    case unspecified, open, capture, switchCamera, close
    /// The watch is showing the camera screen: stream `CameraPreview`.
    case previewOn
    case previewOff
    case unrecognized(Int32)

    public init(rawValue: Int32) {
        switch rawValue {
        case 0: self = .unspecified
        case 1: self = .open
        case 2: self = .capture
        case 3: self = .switchCamera
        case 4: self = .close
        case 5: self = .previewOn
        case 6: self = .previewOff
        default: self = .unrecognized(rawValue)
        }
    }

    public var rawValue: Int32 {
        switch self {
        case .unspecified: 0
        case .open: 1
        case .capture: 2
        case .switchCamera: 3
        case .close: 4
        case .previewOn: 5
        case .previewOff: 6
        case .unrecognized(let value): value
        }
    }
}

public enum CameraResult: ProtoEnum {
    case unspecified, saved, failed, notAuthorized, appNotActive
    case unrecognized(Int32)

    public init(rawValue: Int32) {
        switch rawValue {
        case 0: self = .unspecified
        case 1: self = .saved
        case 2: self = .failed
        case 3: self = .notAuthorized
        case 4: self = .appNotActive
        default: self = .unrecognized(rawValue)
        }
    }

    public var rawValue: Int32 {
        switch self {
        case .unspecified: 0
        case .saved: 1
        case .failed: 2
        case .notAuthorized: 3
        case .appNotActive: 4
        case .unrecognized(let value): value
        }
    }
}
