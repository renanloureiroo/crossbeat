import SwiftUI
import UIKit

/// Single screen: environment, role, Bluetooth state of the active role and the
/// test notifications (research.md R6, R10).
struct ContentView: View {
    let model: ProbeModel
    @State private var chosenRole: ProbeRole = .notifierOnly
    @State private var count = 5
    @State private var interval = 1.0

    var body: some View {
        NavigationStack {
            Form {
                Section("Ambiente") {
                    LabeledContent("iOS", value: UIDevice.current.systemVersion)
                    LabeledContent("ios-probe", value: ProbeModel.appVersion)
                    LabeledContent("Papel ativo", value: model.role.rawValue)
                }

                Section("Papel") {
                    Picker("Próximo papel", selection: $chosenRole) {
                        ForEach(ProbeRole.allCases) { Text($0.rawValue).tag($0) }
                    }
                    Button("Aplicar papel") { model.switchRole(to: chosenRole) }
                        .disabled(chosenRole == model.role && model.nextRole == nil)
                    if let next = model.nextRole {
                        Text("Papel \(next.rawValue) salvo. O Bluetooth deste processo foi encerrado. Feche o app no seletor de apps e abra de novo.")
                            .foregroundStyle(.orange)
                    }
                }

                bluetoothSection

                Section("Notificações de teste") {
                    LabeledContent("Permissão", value: model.notifier.authorized ? "concedida" : "não concedida")
                    if !model.notifier.authorized {
                        Button("Pedir permissão") { Task { await model.notifier.requestAuthorization() } }
                    }
                    Stepper("Quantidade: \(count)", value: $count, in: 1...64)
                    Stepper("Intervalo: \(interval.formatted()) min", value: $interval, in: 1...30, step: 1)
                    Button("Agendar série (#0001 em diante)") {
                        Task { await model.notifier.scheduleSeries(count: count, intervalMinutes: interval) }
                    }
                    if let first = model.notifier.firstFire {
                        LabeledContent("Primeira (--ios-start)") {
                            Text(first).textSelection(.enabled).font(.footnote.monospaced())
                        }
                    }
                    Button("Rajada: 20 em 1 minuto") { Task { await model.notifier.burst() } }
                    Button("Reagendar uma já entregue") { Task { await model.notifier.rescheduleDelivered() } }
                    Button("Cancelar pendentes", role: .destructive) { Task { await model.notifier.cancelPending() } }
                    LabeledContent("Pendentes", value: "\(model.notifier.pending)")
                    if !model.notifier.message.isEmpty {
                        Text(model.notifier.message).font(.footnote)
                    }
                }
            }
            .navigationTitle("CB Probe")
            .task {
                chosenRole = model.role
                await model.notifier.refresh()
            }
            .refreshable { await model.notifier.refresh() }
            .onOpenURL { url in Task { await RemoteControl.handle(url, model: model) } }
        }
    }

    @ViewBuilder
    private var bluetoothSection: some View {
        Section("Bluetooth") {
            if let central = model.central {
                LabeledContent("Estado", value: central.bluetooth)
                LabeledContent("Procurando", value: central.scanning ? "sim" : "não")
                LabeledContent("Relógio", value: central.watchName ?? "—")
                LabeledContent("Conexão", value: central.connection)
                LabeledContent("ancsAuthorized", value: central.ancsAuthorized.map { $0 ? "sim" : "não" } ?? "—")
                LabeledContent("Restaurado pelo iOS", value: central.restored ? "sim" : "não")
                if !central.lastEvent.isEmpty { Text(central.lastEvent).font(.footnote) }
                Button("Esquecer relógio e procurar de novo") { central.forgetWatch() }
            } else if let peripheral = model.peripheral {
                LabeledContent("Estado", value: peripheral.bluetooth)
                LabeledContent("Anunciando", value: peripheral.advertising ? "sim" : "não")
                LabeledContent("Leituras da informação", value: "\(peripheral.infoReads)")
                LabeledContent("Restaurado pelo iOS", value: peripheral.restored ? "sim" : "não")
                if let error = peripheral.lastError { Text(error).font(.footnote).foregroundStyle(.red) }
            } else {
                Text(model.role == .notifierOnly
                     ? "Papel notifier-only: nenhum gerenciador de Bluetooth foi criado."
                     : "Bluetooth encerrado. Reabra o app.")
                    .font(.footnote)
            }
        }
    }
}
