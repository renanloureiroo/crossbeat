import AVFoundation
import CrossbeatProtocol
import Photos
import UIKit

/// Camera remote (spec 005, US3). iOS only allows the camera in the foreground, so a command
/// that arrives with the app in the background answers `CAMERA_RESULT_APP_NOT_ACTIVE`.
/// Every command gets a `CameraState` reply; local changes (the user taps the shutter or closes
/// the camera, the app goes to the background) are published through `onStateChange`.
@MainActor
@Observable
final class CameraController {
    /// Drives the full-screen camera.
    var isPresented = false
    private(set) var isRunning = false
    private(set) var isFront = false
    private(set) var isCapturing = false
    private(set) var countdown: Int?
    private(set) var lastResult: CameraResult = .unspecified
    private(set) var lastThumbnail: Data?
    private(set) var message: String?

    /// Created on first use, so the capture session only exists once the camera is opened.
    @ObservationIgnored private(set) lazy var engine = CaptureEngine(previewGate: previewGate) { [weak self] jpeg, ticket in
        // Called on the video queue, only for a frame the pacer allowed.
        Task { @MainActor in self?.sendPreview(jpeg, ticket: ticket) }
    }
    /// Sends a state the watch did not ask for.
    @ObservationIgnored var onStateChange: ((CameraState) -> Void)?
    /// Hands a live preview frame to the link, with what to call when the link took the whole
    /// frame. Returns `false` when the link did not take it; the frame is then dropped.
    @ObservationIgnored var onPreviewFrame: ((CameraPreview, @escaping @MainActor () -> Void) -> Bool)?

    /// Live preview (FR-010 of spec 005): on between `PREVIEW_ON` and `PREVIEW_OFF`, the camera
    /// closing or the session ending.
    @ObservationIgnored private var isPreviewOn = false
    @ObservationIgnored private let previewGate = PreviewGate()
    /// `sequence` of the last frame the link took. Never goes back while the app runs.
    @ObservationIgnored private var previewSequence: UInt32 = 0

    private var isAppActive: Bool { UIApplication.shared.applicationState == .active }

    var state: CameraState {
        CameraState(ready: isPresented && isRunning, front: isFront, lastResult: lastResult, thumbnailJpeg: lastThumbnail ?? Data())
    }

    // MARK: Commands from the watch

    func handle(_ command: CameraCommand) async -> CameraState {
        switch command.action {
        case .open:
            await open()
        case .capture:
            if !isAppActive {
                lastResult = .appNotActive
            } else {
                if !(isPresented && isRunning) { await open() }
                if isRunning { await capture(timer: Int(min(command.timerSeconds, 30))) }
            }
        case .switchCamera:
            await switchCamera()
        case .close:
            await close()
        case .previewOn:
            // Only with the camera open and running. Otherwise it is ignored, and the reply
            // (`ready: false`) tells the watch why nothing comes.
            if isPresented && isRunning { setPreview(true) }
        case .previewOff:
            setPreview(false)
        case .unspecified, .unrecognized:
            break
        }
        return state
    }

    // MARK: Actions

    func open() async {
        #if DEBUG
        if DemoMode.isActive { return }  // the demo never opens the camera
        #endif
        guard isAppActive else {
            lastResult = .appNotActive
            return
        }
        guard await Self.requestCameraAccess() else {
            lastResult = .notAuthorized
            message = "Permita o acesso à câmera nos Ajustes para usar o controle remoto."
            return
        }
        isPresented = true
        await startSession()
    }

    /// The user opened the camera from the app.
    func openFromApp() {
        Task {
            await open()
            publish()
        }
    }

    func close() async {
        countdown = nil
        setPreview(false)
        isPresented = false
        await engine.stop()
        isRunning = false
    }

    func closeFromApp() {
        Task {
            await close()
            publish()
        }
    }

    func switchCamera() async {
        let front = !isFront
        do {
            if isRunning { try await engine.select(front: front) }
            isFront = front
        } catch {
            message = "Não foi possível trocar de câmera."
        }
    }

    func switchFromApp() {
        Task {
            await switchCamera()
            publish()
        }
    }

    func captureFromApp(timer: Int = 0) {
        Task {
            await capture(timer: timer)
            publish()
        }
    }

    /// Optional countdown, then the photo, saved to the photo library.
    func capture(timer: Int) async {
        guard isRunning, !isCapturing else { return }
        isCapturing = true
        defer {
            isCapturing = false
            countdown = nil
        }
        for remaining in stride(from: timer, to: 0, by: -1) {
            countdown = remaining
            try? await Task.sleep(for: .seconds(1))
            guard isRunning else { return }
        }
        countdown = nil
        do {
            let photo = try await engine.capture()
            guard await Self.requestPhotoLibraryAccess() else {
                lastResult = .notAuthorized
                message = "Permita adicionar fotos à Fototeca nos Ajustes."
                return
            }
            try await PHPhotoLibrary.shared().performChanges {
                PHAssetCreationRequest.forAsset().addResource(with: .photo, data: photo, options: nil)
            }
            lastResult = .saved
            message = nil
            lastThumbnail = await Task.detached(priority: .userInitiated) {
                Thumbnail.make(from: photo, maxBytes: CameraState.maxThumbnailBytes)
            }.value
        } catch {
            lastResult = .failed
            message = "Não foi possível salvar a foto."
        }
    }

    /// Foreground/background: the session cannot run in the background.
    func scenePhaseChanged(active: Bool) {
        guard isPresented else { return }
        Task {
            if active {
                await startSession()
                lastResult = .unspecified
            } else {
                await engine.stop()
                isRunning = false
                lastResult = .appNotActive
            }
            publish()
        }
    }

    private func startSession() async {
        do {
            try await engine.start(front: isFront)
            isRunning = true
        } catch {
            isRunning = false
            lastResult = .failed
            message = "Não foi possível abrir a câmera."
        }
    }

    private func publish() {
        onStateChange?(state)
    }

    // MARK: Live preview

    /// The session with the watch ended: stop streaming.
    func sessionDidEnd() {
        setPreview(false)
    }

    private func setPreview(_ on: Bool) {
        guard on != isPreviewOn else { return }
        isPreviewOn = on
        previewGate.setOn(on)
        engine.setPreviewEnabled(on)
    }

    /// One encoded frame from the video queue. The pacer already holds its slot (`ticket`), so
    /// the next frame is only built after the link took this one or it was dropped here.
    private func sendPreview(_ jpeg: Data, ticket: PreviewPacer.Ticket) {
        let gate = previewGate
        guard isPreviewOn, isRunning, let send = onPreviewFrame else {
            gate.finish(ticket)
            return
        }
        let preview = CameraPreview(jpeg: jpeg, sequence: previewSequence &+ 1)
        if send(preview, { gate.finish(ticket) }) {
            previewSequence = preview.sequence
        } else {
            gate.finish(ticket)  // link busy or frame too big for it: drop
        }
    }

    // MARK: Permissions

    private static func requestCameraAccess() async -> Bool {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: true
        case .notDetermined: await AVCaptureDevice.requestAccess(for: .video)
        default: false
        }
    }

    private static func requestPhotoLibraryAccess() async -> Bool {
        switch PHPhotoLibrary.authorizationStatus(for: .addOnly) {
        case .authorized, .limited: return true
        case .notDetermined:
            let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
            return status == .authorized || status == .limited
        default: return false
        }
    }
}
