import SwiftUI

/// The three tabs of the app.
enum AppTab: Hashable {
    case status, health, features
}

struct RootView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.scenePhase) private var scenePhase
    @State private var tab = RootView.initialTab

    var body: some View {
        @Bindable var camera = model.camera
        TabView(selection: $tab) {
            StatusView()
                .tabItem { TabLabel(title: "Status", symbol: "waveform.path.ecg") }
                .tag(AppTab.status)
            HealthView()
                .tabItem { TabLabel(title: "Saúde", symbol: "heart") }
                .tag(AppTab.health)
            FeaturesView()
                .tabItem { TabLabel(title: "Recursos", symbol: "square.grid.2x2") }
                .tag(AppTab.features)
        }
        .safeAreaInset(edge: .top) {
            if model.findDevice.isRinging {
                RingingBanner { model.findDevice.stopRinging() }
            }
        }
        .fullScreenCover(isPresented: $camera.isPresented, onDismiss: {
            Task { await model.camera.close() }
        }) {
            CameraView()
                .environment(model)
                .preferredColorScheme(.dark)
        }
        .onChange(of: scenePhase) { _, phase in
            model.scenePhaseChanged(active: phase == .active)
        }
        .tint(Theme.Palette.blueLight)
        .background(Theme.Palette.night)
        .preferredColorScheme(.dark)
    }

    private static var initialTab: AppTab {
        #if DEBUG
        if let tab = DemoMode.initialTab { return tab }
        #endif
        return .status
    }
}

/// A tab bar item with the outline symbol of the design (SwiftUI would pick the filled one).
private struct TabLabel: View {
    let title: String
    let symbol: String

    var body: some View {
        Label(title, systemImage: symbol)
            .environment(\.symbolVariants, .none)
    }
}

/// Shown while the watch makes the iPhone ring.
struct RingingBanner: View {
    let stop: () -> Void

    var body: some View {
        HStack(spacing: Theme.Spacing.item) {
            Image(systemName: "speaker.wave.3.fill")
                .font(.title2)
                .symbolEffect(.variableColor.iterative)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: Theme.Spacing.tight) {
                Text("O relógio está procurando o iPhone")
                    .font(Theme.Typography.headline)
                Text("O som para sozinho em 1 minuto.")
                    .font(Theme.Typography.note)
            }
            .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
            Button(action: stop) {
                Text("Parar")
                    .font(Theme.Typography.button)
                    .foregroundStyle(Theme.Palette.pulse)
                    .padding(.horizontal, Theme.Spacing.item)
                    .frame(minWidth: Theme.Size.touch, minHeight: Theme.Size.touch)
                    .background(Theme.Palette.night, in: Capsule())
                    .contentShape(Capsule())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Parar o som do iPhone")
        }
        // Dark text on the danger fill: 4.9:1 (white would be 3.9:1).
        .foregroundStyle(Theme.Palette.night)
        .padding(Theme.Spacing.item)
        .background(Theme.Palette.danger, in: RoundedRectangle(cornerRadius: Theme.Radius.button, style: .continuous))
        .padding(.horizontal, Theme.Spacing.screen)
    }
}
