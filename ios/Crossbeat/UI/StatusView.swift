import CrossbeatProtocol
import SwiftUI
import UIKit

struct StatusView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        Screen(title: "Status") {
            if !model.peripheral.isStarted {
                bluetoothPermission
            }
            linkCard
            if model.peripheral.isConnected {
                backgroundCard
            } else {
                pairingCard
            }
            detailsSection
        }
    }

    // MARK: Bluetooth permission

    private var bluetoothPermission: some View {
        Card {
            VStack(alignment: .leading, spacing: Theme.Spacing.small) {
                Text("Bluetooth")
                    .font(Theme.Typography.headline)
                    .foregroundStyle(Theme.Palette.pulse)
                Text("O Crossbeat usa o Bluetooth para o relógio encontrar o iPhone e manter a conexão, também com o app em segundo plano. Nada sai dos seus aparelhos.")
                    .font(Theme.Typography.secondary)
                    .foregroundStyle(Theme.Palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Button("Permitir Bluetooth") { model.startBluetooth() }
                .buttonStyle(FilledButtonStyle())
        }
    }

    // MARK: Link

    private var linkCard: some View {
        let peripheral = model.peripheral
        let rows = linkRows
        return Card {
            HStack(spacing: Theme.Spacing.item) {
                CrossbeatMark()
                    .opacity(model.session.isReady ? 1 : 0.45)
                VStack(alignment: .leading, spacing: Theme.Spacing.tight) {
                    Text(linkTitle)
                        .font(Theme.Typography.cardTitle)
                        .foregroundStyle(Theme.Palette.pulse)
                    ForEach(linkDetails, id: \.self) { detail in
                        Text(detail)
                            .font(Theme.Typography.secondary)
                            .foregroundStyle(Theme.Palette.textSecondary)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
            }
            .accessibilityElement(children: .combine)

            if model.session.watch?.handshake == .incompatible {
                Notice(kind: .warning, text: "Versões incompatíveis. Atualize o Crossbeat no relógio e no iPhone.")
            }
            if let error = peripheral.lastError {
                Notice(kind: .error, text: error)
            }
            if peripheral.bluetooth == .unauthorized {
                Button("Abrir Ajustes") { openSettings() }
                    .buttonStyle(NeutralButtonStyle())
            }

            if !rows.isEmpty {
                RowDivider()
                ForEach(rows) { row in
                    Row(title: row.title, titleColor: Theme.Palette.textSecondary, minHeight: 0) {
                        HStack(spacing: Theme.Spacing.tight) {
                            if row.charging {
                                Image(systemName: "bolt.fill")
                                    .foregroundStyle(Theme.Palette.success)
                                    .accessibilityLabel("Carregando")
                            }
                            RowValue(text: row.value, color: row.color, font: Theme.Typography.rowValue)
                        }
                    }
                    .accessibilityElement(children: .combine)
                }
            }
        }
    }

    private struct LinkRow: Identifiable {
        let title: String
        let value: String
        var color = Theme.Palette.pulse
        var charging = false

        var id: String { title }
    }

    private var linkRows: [LinkRow] {
        var rows: [LinkRow] = []
        let isConnected = model.peripheral.isConnected
        if let battery = model.battery.watch {
            rows.append(LinkRow(title: "Bateria do relógio", value: "\(battery.batteryPercent)%", charging: battery.charging))
        } else if isConnected {
            rows.append(LinkRow(title: "Bateria do relógio", value: "—"))
        }
        // The iPhone cannot read the "share notifications" switch of iOS. What it knows is the
        // app list the watch builds from the notifications it reads through ANCS, which only
        // work with sharing allowed: a non-empty list means it was allowed.
        if !model.filters.apps.isEmpty {
            rows.append(LinkRow(title: "Notificações no relógio", value: "Permitidas", color: Theme.Palette.success))
        } else if model.session.isReady {
            rows.append(LinkRow(title: "Notificações no relógio", value: "Nenhuma ainda", color: Theme.Palette.textSecondary))
        }
        return rows
    }

    private var linkTitle: String {
        let peripheral = model.peripheral
        switch peripheral.bluetooth {
        case .notStarted: return "Bluetooth não iniciado"
        case .unauthorized: return "Sem permissão de Bluetooth"
        case .poweredOff: return "Bluetooth desligado"
        case .unsupported: return "Bluetooth indisponível"
        case .resetting, .unknown: return "Iniciando o Bluetooth…"
        case .poweredOn:
            if peripheral.isConnected { return model.session.isReady ? "Relógio conectado" : "Conectando…" }
            return peripheral.isAdvertising ? "Aguardando o relógio" : "Preparando…"
        }
    }

    /// The lines under the title: the watch and since when, or what is missing.
    private var linkDetails: [String] {
        let peripheral = model.peripheral
        var details: [String] = []
        switch peripheral.bluetooth {
        case .unauthorized:
            details.append("Permita o Bluetooth para o Crossbeat em Ajustes.")
        case .poweredOff:
            details.append("Ligue o Bluetooth na Central de Controle ou em Ajustes.")
        case .poweredOn:
            if let watch = model.session.watch {
                var line = watch.name ?? "Galaxy Watch"
                if let since = peripheral.connectedSince {
                    line += " · desde \(since.formatted(.dateTime.hour().minute()))"
                }
                details.append(line)
                if watch.handshake == .waitingHello {
                    details.append("Esperando o relógio se apresentar…")
                }
            } else if peripheral.isAdvertising {
                details.append("O iPhone está visível para o relógio.")
            }
        default:
            break
        }
        if !peripheral.isConnected, let since = peripheral.disconnectedSince {
            details.append("Desconectado desde \(since.formatted(.dateTime.day().month().hour().minute()))")
        }
        return details
    }

    // MARK: Guidance

    /// Shown with the watch connected. States only what the app does.
    private var backgroundCard: some View {
        GuidanceCard(
            title: "Deixe o Crossbeat aberto em segundo plano",
            text: "O app mantém o serviço Bluetooth do relógio ativo em segundo plano. Se as notificações do iPhone não chegarem ao relógio, confira em Ajustes > Bluetooth > (seu relógio) se \"Compartilhar Notificações do Sistema\" está ativado."
        )
    }

    /// Shown while no watch is connected.
    private var pairingCard: some View {
        Card {
            Text("Como parear")
                .font(Theme.Typography.headline)
                .foregroundStyle(Theme.Palette.pulse)
                .accessibilityAddTraits(.isHeader)
            InstructionRow(number: 1, text: "Deixe este app aberto na tela. Na primeira vez, o iOS só mostra o iPhone ao relógio com o app em primeiro plano.")
            InstructionRow(number: 2, text: "Abra o Crossbeat no relógio e toque em Parear iPhone.")
            InstructionRow(number: 3, text: "Confirme o pareamento no relógio e no iPhone.")
            InstructionRow(number: 4, text: "Quando o iOS perguntar, permita compartilhar as notificações com o relógio. Sem isso, as notificações do iPhone não aparecem no relógio.")
            RowDivider()
            Text("Se as notificações não chegarem, confira em Ajustes > Bluetooth > (seu relógio) se \"Compartilhar Notificações do Sistema\" está ativado.")
                .font(Theme.Typography.note)
                .foregroundStyle(Theme.Palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    // MARK: Details

    private var detailsSection: some View {
        SectionBlock(title: "Detalhes") {
            RowCard {
                Row(title: "Bateria do iPhone") {
                    if let battery = model.battery.phone {
                        BatteryText(status: battery)
                    } else {
                        RowValue(text: "—")
                            .accessibilityLabel("Desconhecida")
                    }
                }
                .accessibilityElement(children: .combine)
                if let version = model.session.watch?.appVersion {
                    RowDivider()
                    Row(title: "Crossbeat no relógio") { RowValue(text: "Versão \(version)") }
                        .accessibilityElement(children: .combine)
                }
                if !model.peripheral.isConnected, model.battery.watch != nil, let date = model.battery.watchUpdatedAt {
                    RowDivider()
                    Row(title: "Bateria do relógio atualizada") { relativeValue(date) }
                        .accessibilityElement(children: .combine)
                }
                if let lastSeen = model.peripheral.lastSeen {
                    RowDivider()
                    Row(title: "Última atividade") { relativeValue(lastSeen) }
                        .accessibilityElement(children: .combine)
                }
            }
        }
    }

    private func relativeValue(_ date: Date) -> some View {
        Text(date, style: .relative)
            .font(Theme.Typography.secondary)
            .foregroundStyle(Theme.Palette.textSecondary)
            .multilineTextAlignment(.trailing)
    }

    private func openSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
    }
}

/// A battery level, with a bolt while charging.
struct BatteryText: View {
    let status: DeviceStatus

    var body: some View {
        HStack(spacing: Theme.Spacing.tight) {
            if status.charging {
                Image(systemName: "bolt.fill")
                    .foregroundStyle(Theme.Palette.success)
                    .accessibilityLabel("Carregando")
            }
            RowValue(text: "\(status.batteryPercent)%")
        }
    }
}

/// A card with a title and a paragraph.
struct GuidanceCard: View {
    let title: String
    let text: String

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.small) {
            Text(title)
                .font(Theme.Typography.rowValue)
                .foregroundStyle(Theme.Palette.pulse)
            Text(text)
                .font(Theme.Typography.secondary)
                .foregroundStyle(Theme.Palette.textSecondary)
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(.horizontal, Theme.Spacing.card)
        .padding(.vertical, Theme.Spacing.screen)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.Palette.surface, in: RoundedRectangle(cornerRadius: Theme.Radius.card, style: .continuous))
    }
}

struct InstructionRow: View {
    let number: Int
    let text: String

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.item) {
            Text("\(number)")
                .font(Theme.Typography.sectionLabel)
                .foregroundStyle(Theme.Palette.blueLight)
                .frame(width: 24, height: 24)
                .background(Theme.Palette.surfaceRaised, in: Circle())
            Text(text)
                .font(Theme.Typography.secondary)
                .foregroundStyle(Theme.Palette.pulse)
                .fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("Passo \(number): \(text)")
    }
}
