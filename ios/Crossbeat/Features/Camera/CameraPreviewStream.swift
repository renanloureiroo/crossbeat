import AVFoundation
import CoreImage
import CrossbeatProtocol
import Foundation
import os

/// Decides which camera frames become live preview frames (FR-010 of spec 005). Shared by the
/// video queue, which asks for every frame, and the main actor, which turns the preview on and
/// off and reports when the link took a frame. The rule itself is `PreviewPacer`.
final class PreviewGate: Sendable {
    private struct State: Sendable {
        var isOn = false
        var pacer = PreviewPacer()
    }

    private let state = OSAllocatedUnfairLock(initialState: State())

    func setOn(_ isOn: Bool) {
        state.withLock {
            $0.isOn = isOn
            $0.pacer.reset()
        }
    }

    /// A ticket when a frame may be built now, `nil` when the frame must be dropped.
    func begin() -> PreviewPacer.Ticket? {
        state.withLock { $0.isOn ? $0.pacer.begin() : nil }
    }

    /// The frame was handed to the link, or given up.
    func finish(_ ticket: PreviewPacer.Ticket) {
        state.withLock { $0.pacer.finish(ticket) }
    }
}

/// Turns camera frames into `CameraPreview` JPEGs: a center-cropped square of at most 240 px a
/// side and 5 KiB. Every frame the gate refuses returns at once, so nothing is queued and
/// nothing leaves the video queue except the encoded data of an allowed frame. Frame contents
/// are never logged.
///
/// `@unchecked Sendable`: the mutable state (`step`, the Core Image context) is only used on the
/// video queue, where AVFoundation calls the delegate serially.
final class PreviewFrameEncoder: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    /// Side and JPEG quality to try, from best to smallest, until the frame fits.
    private static let steps: [(side: CGFloat, quality: Double)] = [
        (240, 0.6), (240, 0.45), (240, 0.3), (200, 0.3), (160, 0.3), (128, 0.25), (96, 0.2),
    ]

    private let gate: PreviewGate
    private let onFrame: @Sendable (Data, PreviewPacer.Ticket) -> Void
    private let context = CIContext(options: [.cacheIntermediates: false])
    private let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
    /// The step that fit last time: the next frame starts there instead of at the top.
    private var step = 0

    init(gate: PreviewGate, onFrame: @escaping @Sendable (Data, PreviewPacer.Ticket) -> Void) {
        self.gate = gate
        self.onFrame = onFrame
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard let ticket = gate.begin() else { return }  // preview off, frame in flight or too soon
        guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer), let jpeg = encode(pixelBuffer) else {
            gate.finish(ticket)
            return
        }
        onFrame(jpeg, ticket)
    }

    /// The connection already delivers the frame upright and mirrored for the front camera.
    private func encode(_ pixelBuffer: CVPixelBuffer) -> Data? {
        let source = CIImage(cvPixelBuffer: pixelBuffer)
        let extent = source.extent
        let side = min(extent.width, extent.height).rounded(.down)
        guard side >= 1 else { return nil }
        let crop = CGRect(
            x: (extent.midX - side / 2).rounded(.down), y: (extent.midY - side / 2).rounded(.down),
            width: side, height: side
        )
        let square = source.cropped(to: crop)
            .transformed(by: CGAffineTransform(translationX: -crop.minX, y: -crop.minY))

        var index = step
        while index < Self.steps.count {
            let candidate = Self.steps[index]
            let target = min(candidate.side, side).rounded(.down)
            let scale = target / side
            let scaled = square
                .transformed(by: CGAffineTransform(scaleX: scale, y: scale), highQualityDownsample: true)
                .cropped(to: CGRect(x: 0, y: 0, width: target, height: target))
            let options = [CIImageRepresentationOption(rawValue: kCGImageDestinationLossyCompressionQuality as String): candidate.quality]
            if let jpeg = context.jpegRepresentation(of: scaled, colorSpace: colorSpace, options: options),
               jpeg.count <= CameraPreview.maxBytes {
                // With plenty of room left, try one step better on the next frame.
                step = jpeg.count < CameraPreview.maxBytes / 2 ? max(0, index - 1) : index
                return jpeg
            }
            index += 1
        }
        step = Self.steps.count - 1
        return nil
    }
}
