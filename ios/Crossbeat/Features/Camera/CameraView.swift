import AVFoundation
import SwiftUI

/// Full-screen camera shown while the watch (or the user) uses the camera remote.
struct CameraView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let camera = model.camera
        ZStack {
            Theme.Palette.black.ignoresSafeArea()
            CameraViewfinder(session: camera.engine.session)
                .ignoresSafeArea()
                .opacity(camera.isRunning ? 1 : 0)

            if let countdown = camera.countdown {
                Text("\(countdown)")
                    .font(Theme.Typography.display(size: 120))
                    .foregroundStyle(Theme.Palette.white)
                    .shadow(color: Theme.Palette.black.opacity(0.5), radius: 8)
                    .accessibilityLabel("Foto em \(countdown) segundos")
            }

            VStack {
                HStack {
                    Button {
                        camera.closeFromApp()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.title3.weight(.semibold))
                            .frame(width: Theme.Size.touch, height: Theme.Size.touch)
                            .background(Self.chrome, in: Circle())
                            .contentShape(Circle())
                    }
                    .accessibilityLabel("Fechar câmera")
                    Spacer()
                    Label("Controlada pelo relógio", systemImage: "applewatch")
                        .font(Theme.Typography.sectionLabel)
                        .padding(.horizontal, Theme.Spacing.item)
                        .frame(minHeight: Theme.Size.touch)
                        .background(Self.chrome, in: Capsule())
                }
                .foregroundStyle(Theme.Palette.pulse)
                .padding(.horizontal, Theme.Spacing.screen)
                .padding(.top, Theme.Spacing.small)

                if let message = camera.message {
                    Notice(kind: .warning, text: message)
                        .padding(Theme.Spacing.item)
                        .background(Theme.Palette.surface, in: RoundedRectangle(cornerRadius: Theme.Radius.control, style: .continuous))
                        .padding(.horizontal, Theme.Spacing.screen)
                }

                Spacer()

                HStack(alignment: .center) {
                    thumbnail(camera.lastThumbnail)
                        .frame(width: 56, height: 56)
                    Spacer()
                    Button {
                        camera.captureFromApp()
                    } label: {
                        Circle()
                            .strokeBorder(Theme.Palette.white, lineWidth: 4)
                            .frame(width: 76, height: 76)
                            .overlay(Circle().fill(Theme.Palette.white).padding(8))
                            .opacity(camera.isRunning && !camera.isCapturing ? 1 : 0.4)
                    }
                    .disabled(!camera.isRunning || camera.isCapturing)
                    .accessibilityLabel("Tirar foto")
                    Spacer()
                    Button {
                        camera.switchFromApp()
                    } label: {
                        Image(systemName: "arrow.triangle.2.circlepath.camera")
                            .font(.title2)
                            .frame(width: 56, height: 56)
                            .background(Self.chrome, in: Circle())
                            .contentShape(Circle())
                    }
                    .foregroundStyle(Theme.Palette.pulse)
                    .accessibilityLabel(camera.isFront ? "Usar câmera traseira" : "Usar câmera frontal")
                }
                .padding(.horizontal, Theme.Spacing.card)
                .padding(.bottom, Theme.Spacing.card)
            }
        }
    }

    /// Behind the controls drawn over the preview: dark enough for the light icons on any scene.
    private static var chrome: Color { Theme.Palette.night.opacity(0.72) }

    @ViewBuilder
    private func thumbnail(_ data: Data?) -> some View {
        if let data, let image = UIImage(data: data) {
            Image(uiImage: image)
                .resizable()
                .scaledToFill()
                .clipShape(RoundedRectangle(cornerRadius: Theme.Radius.thumbnail, style: .continuous))
                .accessibilityLabel("Última foto")
        } else {
            Color.clear
        }
    }
}

/// `AVCaptureVideoPreviewLayer` in SwiftUI. (`CameraPreview` is the protocol message of the live
/// preview sent to the watch.)
struct CameraViewfinder: UIViewRepresentable {
    let session: AVCaptureSession

    func makeUIView(context: Context) -> PreviewView {
        let view = PreviewView()
        view.previewLayer.session = session
        view.previewLayer.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ uiView: PreviewView, context: Context) {}

    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var previewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }
}
