import AVFoundation
import CrossbeatProtocol
import Foundation
import ImageIO
import UniformTypeIdentifiers

enum CameraError: Error {
    case noCamera
    case cannotAddInput
    case cannotAddOutput
    case noPhotoData
}

/// Owns the `AVCaptureSession`. Every session call runs on one serial queue (AVFoundation's
/// `startRunning` blocks), which is what makes the `@unchecked Sendable` sound.
final class CaptureEngine: @unchecked Sendable {
    let session = AVCaptureSession()

    private let queue = DispatchQueue(label: "com.renanloureiroo.crossbeat.camera")
    /// Video frames for the live preview arrive here, away from the session queue.
    private let videoQueue = DispatchQueue(label: "com.renanloureiroo.crossbeat.camera.preview", qos: .utility)
    private let photoOutput = AVCapturePhotoOutput()
    private let videoOutput = AVCaptureVideoDataOutput()
    private let previewEncoder: PreviewFrameEncoder
    /// Whether the video output delivers frames. Only touched on `queue`.
    private var isPreviewEnabled = false
    private var input: AVCaptureDeviceInput?
    private var isConfigured = false
    private var inFlight: [Int64: PhotoCaptureDelegate] = [:]

    /// - Parameters:
    ///   - previewGate: decides which frames become live preview frames.
    ///   - onPreviewFrame: receives each encoded preview frame, on the video queue.
    init(previewGate: PreviewGate, onPreviewFrame: @escaping @Sendable (Data, PreviewPacer.Ticket) -> Void) {
        previewEncoder = PreviewFrameEncoder(gate: previewGate, onFrame: onPreviewFrame)
    }

    /// Turns the delivery of video frames for the live preview on or off. With it off the video
    /// connection is disabled, so no frame is produced at all.
    func setPreviewEnabled(_ enabled: Bool) {
        queue.async {
            self.isPreviewEnabled = enabled
            self.applyPreviewConnection()
        }
    }

    /// Configures the session (first time) with the requested camera and starts it.
    func start(front: Bool) async throws {
        try await run {
            try self.configure(front: front)
            if !self.session.isRunning { self.session.startRunning() }
        }
    }

    func stop() async {
        try? await run {
            if self.session.isRunning { self.session.stopRunning() }
        }
    }

    func select(front: Bool) async throws {
        try await run { try self.configure(front: front) }
    }

    /// Takes one photo and returns its file data (JPEG or HEIC).
    func capture() async throws -> Data {
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Data, Error>) in
            queue.async {
                let settings: AVCapturePhotoSettings
                if self.photoOutput.availablePhotoCodecTypes.contains(.jpeg) {
                    settings = AVCapturePhotoSettings(format: [AVVideoCodecKey: AVVideoCodecType.jpeg])
                } else {
                    settings = AVCapturePhotoSettings()
                }
                if let connection = self.photoOutput.connection(with: .video), connection.isVideoRotationAngleSupported(90) {
                    connection.videoRotationAngle = 90  // the app is portrait only
                }
                let id = settings.uniqueID
                let delegate = PhotoCaptureDelegate { result in
                    self.queue.async { self.inFlight[id] = nil }
                    continuation.resume(with: result)
                }
                self.inFlight[id] = delegate
                self.photoOutput.capturePhoto(with: settings, delegate: delegate)
            }
        }
    }

    // Runs on `queue`.
    private func configure(front: Bool) throws {
        let position: AVCaptureDevice.Position = front ? .front : .back
        if isConfigured, input?.device.position == position { return }
        guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: position) else {
            throw CameraError.noCamera
        }
        let newInput = try AVCaptureDeviceInput(device: device)
        session.beginConfiguration()
        defer { session.commitConfiguration() }
        if !isConfigured { session.sessionPreset = .photo }
        if let input { session.removeInput(input) }
        guard session.canAddInput(newInput) else {
            if let input { session.addInput(input) }
            throw CameraError.cannotAddInput
        }
        session.addInput(newInput)
        input = newInput
        if !isConfigured {
            guard session.canAddOutput(photoOutput) else { throw CameraError.cannotAddOutput }
            session.addOutput(photoOutput)
            photoOutput.maxPhotoQualityPrioritization = .balanced
            // Without the video output the camera still works; only the live preview is missing.
            if session.canAddOutput(videoOutput) {
                videoOutput.alwaysDiscardsLateVideoFrames = true
                videoOutput.setSampleBufferDelegate(previewEncoder, queue: videoQueue)
                session.addOutput(videoOutput)
            }
            isConfigured = true
        }
        applyPreviewConnection()  // a new input means a new connection
    }

    /// Frames upright (the app is portrait only) and mirrored for the front camera, like the
    /// on-screen preview. Runs on `queue`.
    private func applyPreviewConnection() {
        guard let connection = videoOutput.connection(with: .video) else { return }
        if connection.isVideoRotationAngleSupported(90) { connection.videoRotationAngle = 90 }
        if connection.isVideoMirroringSupported {
            connection.automaticallyAdjustsVideoMirroring = false
            connection.isVideoMirrored = input?.device.position == .front
        }
        connection.isEnabled = isPreviewEnabled
    }

    private func run<T: Sendable>(_ body: @escaping @Sendable () throws -> T) async throws -> T {
        try await withCheckedThrowingContinuation { continuation in
            queue.async { continuation.resume(with: Result { try body() }) }
        }
    }
}

private final class PhotoCaptureDelegate: NSObject, AVCapturePhotoCaptureDelegate, @unchecked Sendable {
    private let completion: @Sendable (Result<Data, Error>) -> Void

    init(completion: @escaping @Sendable (Result<Data, Error>) -> Void) {
        self.completion = completion
    }

    func photoOutput(_ output: AVCapturePhotoOutput, didFinishProcessingPhoto photo: AVCapturePhoto, error: Error?) {
        if let error {
            completion(.failure(error))
        } else if let data = photo.fileDataRepresentation() {
            completion(.success(data))
        } else {
            completion(.failure(CameraError.noPhotoData))
        }
    }
}

/// Small JPEG of a photo for `CameraState.thumbnail_jpeg` (at most 8 KiB): downscale, then lower
/// the quality, then downscale more until it fits.
enum Thumbnail {
    static func make(from photo: Data, maxBytes: Int) -> Data? {
        guard let source = CGImageSourceCreateWithData(photo as CFData, nil) else { return nil }
        var side = 240
        while side >= 32 {
            let options: [CFString: Any] = [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceThumbnailMaxPixelSize: side,
            ]
            guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
            for quality in [0.7, 0.5, 0.35, 0.2, 0.1] {
                if let jpeg = encode(image, quality: quality), jpeg.count <= maxBytes { return jpeg }
            }
            side = side * 7 / 10
        }
        return nil
    }

    private static func encode(_ image: CGImage, quality: Double) -> Data? {
        let data = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil) else { return nil }
        CGImageDestinationAddImage(destination, image, [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary)
        guard CGImageDestinationFinalize(destination) else { return nil }
        return data as Data
    }
}
