import CrossbeatProtocol
import HealthKit
import SwiftUI

struct HealthView: View {
    @Environment(AppModel.self) private var model
    @State private var isRequesting = false
    @State private var showsKinds = false

    var body: some View {
        Screen(title: "Saúde") {
            if !model.health.isAvailable {
                Card {
                    Text("O app Saúde não está disponível neste aparelho.")
                        .font(Theme.Typography.row)
                        .foregroundStyle(Theme.Palette.pulse)
                }
            } else {
                authorizationSection
                sourceSection
                historySection
            }
        }
    }

    // MARK: Authorization

    private var authorizationSection: some View {
        let health = model.health
        let summary = AuthorizationSummary(statuses: HealthWriter.kinds.map { health.statuses[$0.id] ?? .notDetermined })
        return VStack(alignment: .leading, spacing: Theme.Spacing.label) {
            VStack(alignment: .leading, spacing: 0) {
                Button {
                    withAnimation(.snappy) { showsKinds.toggle() }
                } label: {
                    HStack(spacing: Theme.Spacing.small) {
                        VStack(alignment: .leading, spacing: Theme.Spacing.tight) {
                            Text("Apple Health")
                                .font(Theme.Typography.headline)
                                .foregroundStyle(Theme.Palette.pulse)
                            Text(summary.detail)
                                .font(Theme.Typography.secondary)
                                .foregroundStyle(Theme.Palette.textSecondary)
                        }
                        Spacer(minLength: Theme.Spacing.small)
                        Text(summary.badge)
                            .font(Theme.Typography.secondaryStrong)
                            .foregroundStyle(summary.color)
                        Image(systemName: "chevron.down")
                            .font(Theme.Typography.sectionLabel)
                            .foregroundStyle(Theme.Palette.textTertiary)
                            .rotationEffect(.degrees(showsKinds ? 180 : 0))
                    }
                    .frame(minHeight: Theme.Size.row)
                }
                .buttonStyle(RowButtonStyle())
                .accessibilityElement(children: .combine)
                .accessibilityValue(showsKinds ? "Permissões por tipo visíveis" : "Permissões por tipo ocultas")
                .accessibilityHint("Mostra ou oculta as permissões por tipo")

                if showsKinds {
                    ForEach(HealthWriter.kinds) { kind in
                        let status = health.statuses[kind.id] ?? .notDetermined
                        RowDivider()
                        Row(title: kind.label, minHeight: Theme.Size.touch) {
                            RowValue(text: status.label, color: status.color)
                        }
                        .accessibilityElement(children: .combine)
                    }
                }

                if health.needsAuthorization {
                    VStack(alignment: .leading, spacing: Theme.Spacing.item) {
                        Text("O Crossbeat grava no app Saúde a frequência cardíaca, os passos, as calorias, a distância, os andares, o oxigênio no sangue, o sono e os treinos que chegam do relógio. Os dados não passam por nenhum servidor.")
                            .font(Theme.Typography.secondary)
                            .foregroundStyle(Theme.Palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                        Button("Permitir gravar no app Saúde") {
                            isRequesting = true
                            Task {
                                await health.requestAuthorization()
                                isRequesting = false
                            }
                        }
                        .buttonStyle(FilledButtonStyle())
                        .disabled(isRequesting)
                    }
                    .padding(.vertical, Theme.Spacing.small)
                }

                if let error = health.lastError {
                    Notice(kind: .error, text: error)
                        .padding(.vertical, Theme.Spacing.small)
                }
            }
            .padding(.horizontal, Theme.Spacing.card)
            .padding(.vertical, Theme.Spacing.rowCardVertical)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Theme.Palette.surface, in: RoundedRectangle(cornerRadius: Theme.Radius.card, style: .continuous))

            if showsKinds || summary.hasDenied {
                Note(text: "Para mudar uma permissão já respondida, abra Ajustes > Saúde > Acesso a Dados e Dispositivos > Crossbeat. Tipos negados são confirmados ao relógio sem gravar, para a fila dele não crescer.")
            }
        }
    }

    /// The one-line state of the HealthKit write permissions.
    private struct AuthorizationSummary {
        let detail: String
        let badge: String
        let color: Color
        let hasDenied: Bool

        init(statuses: [HKAuthorizationStatus]) {
            let denied = statuses.filter { $0 == .sharingDenied }.count
            let pending = statuses.filter { $0 == .notDetermined }.count
            hasDenied = denied > 0
            if pending > 0 {
                detail = "Gravação ainda não autorizada"
                badge = "Pendente"
                color = Theme.Palette.orange
            } else if denied == statuses.count {
                detail = "Gravação negada"
                badge = "Negado"
                color = Theme.Palette.orange
            } else if denied > 0 {
                detail = denied == 1 ? "1 tipo negado" : "\(denied) tipos negados"
                badge = "Parcial"
                color = Theme.Palette.orange
            } else {
                detail = "Gravação autorizada"
                badge = "Ativo"
                color = Theme.Palette.success
            }
        }
    }

    // MARK: Source

    private var sourceSection: some View {
        @Bindable var preferences = model.health.preferences
        return SectionBlock(
            title: "Fonte de cada dado",
            note: "Passos e distância podem chegar do relógio e do Samsung Health: escolha uma fonte por tipo para não contar em dobro. O que vem da outra fonte é confirmado sem gravar. O relógio não envia calorias ativas; elas vêm do Samsung Health."
        ) {
            RowCard {
                SourceRow(title: "Passos", selection: $preferences.selection.steps)
                RowDivider()
                SourceRow(title: "Calorias ativas", selection: $preferences.selection.activeCalories)
                RowDivider()
                SourceRow(title: "Distância", selection: $preferences.selection.distance)
                RowDivider()
                Row(title: "Sono, SpO2 e treinos") {
                    RowValue(text: PreferredSource.samsungHealth.label)
                }
                .accessibilityElement(children: .combine)
            }
        }
    }

    // MARK: History

    private var historySection: some View {
        let history = model.health.history
        return SectionBlock(
            title: "Últimas sincronizações",
            note: "As últimas \(SyncHistory.limit) sincronizações. Só contagens são guardadas, nunca os valores.",
            accessory: {
                if model.health.isProcessing {
                    ProgressView()
                        .tint(Theme.Palette.blueLight)
                        .accessibilityLabel("Sincronizando")
                }
            },
            content: {
                RowCard {
                    if history.entries.isEmpty {
                        Row(title: "Nenhuma sincronização ainda.", titleColor: Theme.Palette.textSecondary) { EmptyView() }
                    }
                    ForEach(history.entries) { entry in
                        if entry.id != history.entries.first?.id { RowDivider() }
                        SyncEntryRow(entry: entry)
                    }
                }
            }
        )
    }
}

/// One health type and its source: the label and the two choices, stacked when they do not fit
/// side by side (large Dynamic Type sizes).
private struct SourceRow: View {
    let title: String
    @Binding var selection: PreferredSource

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: Theme.Spacing.item) {
                label
                Spacer(minLength: Theme.Spacing.small)
                choice
            }
            VStack(alignment: .leading, spacing: Theme.Spacing.small) {
                label
                choice
            }
            .padding(.vertical, Theme.Spacing.small)
        }
        .frame(minHeight: Theme.Size.row + Theme.Spacing.tight)
    }

    private var label: some View {
        Text(title)
            .font(Theme.Typography.row)
            .foregroundStyle(Theme.Palette.pulse)
            .accessibilityHidden(true)
    }

    private var choice: some View {
        SegmentedChoice(
            title: title,
            options: PreferredSource.allCases.map {
                SegmentedChoice.Option(value: $0, label: $0.shortLabel, accessibilityLabel: $0.label)
            },
            selection: $selection
        )
    }
}

struct SyncEntryRow: View {
    let entry: SyncHistory.Entry

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.tight) {
            HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.item) {
                Text(Self.dateText(entry.date))
                    .font(Theme.Typography.secondary)
                    .foregroundStyle(Theme.Palette.pulse)
                Spacer(minLength: Theme.Spacing.small)
                Text(summary)
                    .font(Theme.Typography.secondary)
                    .foregroundStyle(Theme.Palette.textSecondary)
                    .multilineTextAlignment(.trailing)
            }
            let notes = details
            if !notes.isEmpty {
                Text(notes.joined(separator: " · "))
                    .font(Theme.Typography.note)
                    .foregroundStyle(Theme.Palette.textSecondary)
            }
            if entry.failed > 0 || entry.error != nil {
                Notice(kind: .warning, text: entry.error ?? "Com falhas")
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.vertical, Theme.Spacing.small)
        .frame(maxWidth: .infinity, minHeight: Theme.Size.button, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    /// What was saved, by type: "Sono 9 · FC 48 · Passos 12".
    private var summary: String {
        if entry.saved.isEmpty { return entry.failed > 0 ? "Com falhas" : "Nada gravado" }
        return entry.saved
            .sorted { ($0.value, $1.key) > ($1.value, $0.key) }
            .map { "\(Self.shortLabel($0.key)) \($0.value)" }
            .joined(separator: " · ")
    }

    private var details: [String] {
        var notes: [String] = []
        if entry.skippedByPreference > 0 { notes.append("\(entry.skippedByPreference) de outra fonte") }
        if entry.replacedSleep > 0 { notes.append("\(entry.replacedSleep) estágios de sono substituídos") }
        if entry.denied > 0 { notes.append("\(entry.denied) sem permissão") }
        if entry.waitingAuthorization > 0 { notes.append("\(entry.waitingAuthorization) aguardando permissão") }
        if entry.rejected > 0 { notes.append("\(entry.rejected) recusados pelo app Saúde") }
        if entry.invalid > 0 { notes.append("\(entry.invalid) inválidos") }
        if entry.failed > 0 { notes.append("\(entry.failed) com falha, serão reenviados") }
        return notes
    }

    /// Short names for the type labels stored in the history, so a row fits in one line.
    private static func shortLabel(_ label: String) -> String {
        switch label {
        case "Frequência cardíaca": "FC"
        case "Oxigênio no sangue": "SpO2"
        case "Calorias ativas": "Calorias"
        default: label
        }
    }

    /// "Hoje, 09:40", "Ontem, 22:10" or "25 de nov., 07:30".
    private static func dateText(_ date: Date) -> String {
        let time = date.formatted(.dateTime.hour().minute())
        let calendar = Calendar.current
        if calendar.isDateInToday(date) { return "Hoje, \(time)" }
        if calendar.isDateInYesterday(date) { return "Ontem, \(time)" }
        return "\(date.formatted(.dateTime.day().month(.abbreviated))), \(time)"
    }
}

private extension HKAuthorizationStatus {
    var color: Color {
        switch self {
        case .sharingAuthorized: Theme.Palette.success
        case .sharingDenied: Theme.Palette.orange
        default: Theme.Palette.textSecondary
        }
    }
}
