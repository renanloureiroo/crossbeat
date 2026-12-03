import AVFoundation
import CrossbeatProtocol
import Foundation

/// Find device in both directions (spec 005, US1).
/// - The watch sends `FindDevice(ring: true)`: the iPhone plays a loud tone for up to 60 s, with
///   a `.playback` audio session (background mode `audio`), or a local notification with sound
///   if the session cannot start. `ring: false` or "Parar" stops it.
/// - "Buscar relógio" sends `FindDevice(ring: true/false)` to the watch.
@MainActor
@Observable
final class FindDeviceFeature {
    static let maxRingDuration: Duration = .seconds(60)
    private static let fallbackNotificationId = "find-device"

    /// The iPhone is ringing because the watch asked.
    private(set) var isRinging = false
    /// The iPhone asked the watch to ring.
    private(set) var isFindingWatch = false
    /// The tone could not play and a notification was posted instead.
    private(set) var usedFallback = false

    @ObservationIgnored private let session: Session
    @ObservationIgnored private let notifications: LocalNotifications
    @ObservationIgnored private var player: AVAudioPlayer?
    @ObservationIgnored private var stopTask: Task<Void, Never>?
    @ObservationIgnored private var watchStopTask: Task<Void, Never>?
    private static let tone = ToneGenerator.alarmLoop()

    init(session: Session, notifications: LocalNotifications) {
        self.session = session
        self.notifications = notifications
    }

    var canFindWatch: Bool { session.supports(.findDevice) }

    // MARK: Watch -> iPhone

    func handleRemote(_ message: FindDevice) {
        if message.ring { startRinging() } else { stopRinging() }
    }

    func startRinging() {
        stopTask?.cancel()
        isRinging = true
        if !playTone() {
            usedFallback = true
            Task {
                await notifications.post(
                    id: Self.fallbackNotificationId,
                    title: "O relógio está procurando o iPhone",
                    body: "Abra o Crossbeat para parar."
                )
            }
        }
        stopTask = Task { [weak self] in
            try? await Task.sleep(for: Self.maxRingDuration)
            guard !Task.isCancelled else { return }
            self?.stopRinging()
        }
    }

    func stopRinging() {
        stopTask?.cancel()
        stopTask = nil
        player?.stop()
        player = nil
        if usedFallback { notifications.remove(id: Self.fallbackNotificationId) }
        usedFallback = false
        if isRinging {
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
        isRinging = false
    }

    private func playTone() -> Bool {
        let audio = AVAudioSession.sharedInstance()
        do {
            try audio.setCategory(.playback, mode: .default)
            try audio.setActive(true)
        } catch {
            // In the background a non-mixable session may be refused; a mixable one is not.
            do {
                try audio.setCategory(.playback, mode: .default, options: [.mixWithOthers])
                try audio.setActive(true)
            } catch {
                return false
            }
        }
        do {
            let player = try AVAudioPlayer(data: Self.tone, fileTypeHint: AVFileType.wav.rawValue)
            player.numberOfLoops = -1
            player.volume = 1
            guard player.play() else { return false }
            self.player = player
            return true
        } catch {
            return false
        }
    }

    // MARK: iPhone -> watch

    func toggleFindWatch() {
        setFindingWatch(!isFindingWatch)
    }

    /// Returns whether the message was handed to the link.
    @discardableResult
    func setFindingWatch(_ ring: Bool) -> Bool {
        watchStopTask?.cancel()
        let sent = session.send(.findDevice(FindDevice(ring: ring)), requiring: .findDevice)
        guard sent || !ring else { return false }
        isFindingWatch = ring
        if ring {
            // The watch stops by itself; drop the "Parar" state after the same 60 s.
            watchStopTask = Task { [weak self] in
                try? await Task.sleep(for: Self.maxRingDuration)
                guard !Task.isCancelled else { return }
                self?.isFindingWatch = false
            }
        }
        return sent
    }

    func sessionDidEnd() {
        watchStopTask?.cancel()
        isFindingWatch = false
    }
}

/// Builds the alarm tone in code (no third-party audio file): a 16-bit mono PCM WAV in memory.
enum ToneGenerator {
    static let sampleRate = 22_050

    /// One second: two short beeps and a pause, meant to loop.
    static func alarmLoop() -> Data {
        let beeps: [(start: Double, duration: Double, frequency: Double)] = [
            (0.00, 0.18, 1_760),
            (0.26, 0.18, 2_093),
        ]
        let count = sampleRate
        var samples = [Int16](repeating: 0, count: count)
        let fade = 0.006
        for beep in beeps {
            let first = Int(beep.start * Double(sampleRate))
            let length = Int(beep.duration * Double(sampleRate))
            for i in 0..<length where first + i < count {
                let t = Double(i) / Double(sampleRate)
                let envelope = min(1, t / fade, (beep.duration - t) / fade)
                let value = sin(2 * .pi * beep.frequency * t) * envelope * 0.95
                samples[first + i] = Int16(value * Double(Int16.max))
            }
        }
        return wav(samples)
    }

    static func wav(_ samples: [Int16]) -> Data {
        let dataSize = UInt32(samples.count * 2)
        var data = Data()
        func append<T: FixedWidthInteger>(_ value: T) {
            withUnsafeBytes(of: value.littleEndian) { data.append(contentsOf: $0) }
        }
        data.append(contentsOf: Array("RIFF".utf8))
        append(36 + dataSize)
        data.append(contentsOf: Array("WAVE".utf8))
        data.append(contentsOf: Array("fmt ".utf8))
        append(UInt32(16))                       // PCM chunk size
        append(UInt16(1))                        // PCM
        append(UInt16(1))                        // mono
        append(UInt32(sampleRate))
        append(UInt32(sampleRate * 2))           // byte rate
        append(UInt16(2))                        // block align
        append(UInt16(16))                       // bits per sample
        data.append(contentsOf: Array("data".utf8))
        append(dataSize)
        for sample in samples { append(sample) }
        return data
    }
}
