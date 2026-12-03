import AppIntents

/// "Buscar relógio" and "Parar de tocar" as App Intents (spec 006, FR-012), so they can be run
/// from Siri, Spotlight, the Shortcuts app and the Action button without opening Crossbeat. They
/// run in the app process, in the background, through the same `FindDeviceFeature` as the button
/// in the Recursos tab.

struct FindWatchIntent: AppIntent {
    static let title: LocalizedStringResource = "Buscar relógio"
    static var description: IntentDescription? {
        IntentDescription("Faz o relógio vibrar e tocar para você encontrá-lo.")
    }
    static let openAppWhenRun = false

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let outcome = await AppModel.shared.findWatchFromIntent(ring: true)
        return .result(dialog: FindWatchDialog.dialog(for: outcome, sent: "O Crossbeat pediu ao relógio para tocar."))
    }
}

struct StopFindWatchIntent: AppIntent {
    static let title: LocalizedStringResource = "Parar de tocar"
    static var description: IntentDescription? {
        IntentDescription("Faz o relógio parar de vibrar e tocar depois de um Buscar relógio.")
    }
    static let openAppWhenRun = false

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let outcome = await AppModel.shared.findWatchFromIntent(ring: false)
        return .result(dialog: FindWatchDialog.dialog(for: outcome, sent: "O Crossbeat pediu ao relógio para parar de tocar."))
    }
}

private enum FindWatchDialog {
    /// What Siri or Shortcuts says: the confirmation, or why nothing was sent.
    @MainActor
    static func dialog(for outcome: AppModel.FindWatchOutcome, sent: IntentDialog) -> IntentDialog {
        switch outcome {
        case .sent: sent
        case .bluetoothNotAllowed: "Abra o Crossbeat e permita o Bluetooth"
        case .watchOutOfReach: "Relógio fora de alcance"
        }
    }
}

/// The shortcuts iOS offers without any setup, in Spotlight, Siri and the Shortcuts app.
struct CrossbeatShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: FindWatchIntent(),
            phrases: [
                "Buscar relógio com \(.applicationName)",
                "Encontrar meu relógio com \(.applicationName)",
                "Buscar meu relógio com \(.applicationName)",
                "Onde está meu relógio com \(.applicationName)",
            ],
            shortTitle: "Buscar relógio",
            systemImageName: "scope"
        )
        AppShortcut(
            intent: StopFindWatchIntent(),
            phrases: [
                "Parar de tocar o relógio com \(.applicationName)",
                "Parar a busca do relógio com \(.applicationName)",
            ],
            shortTitle: "Parar de tocar",
            systemImageName: "stop.circle"
        )
    }
}
