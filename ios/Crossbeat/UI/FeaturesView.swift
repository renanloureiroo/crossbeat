import CrossbeatProtocol
import SwiftUI

struct FeaturesView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        NavigationStack {
            Screen(title: "Recursos") {
                findSection
                shortcutsSection
                appsSection
            }
            .task { await model.contacts.refresh() }
        }
    }

    // MARK: Find the watch

    private var findSection: some View {
        let find = model.findDevice
        return VStack(alignment: .leading, spacing: Theme.Spacing.label) {
            Button {
                find.toggleFindWatch()
            } label: {
                Label(
                    find.isFindingWatch ? "Parar o relógio" : "Buscar relógio",
                    systemImage: find.isFindingWatch ? "stop.fill" : "scope"
                )
            }
            .buttonStyle(FilledButtonStyle(
                fill: Theme.Palette.orange,
                height: Theme.Size.prominentButton,
                font: Theme.Typography.prominentButton
            ))
            .disabled(!find.canFindWatch && !find.isFindingWatch)

            if find.isRinging {
                Button {
                    find.stopRinging()
                } label: {
                    Label("Parar o som do iPhone", systemImage: "speaker.slash.fill")
                }
                .buttonStyle(FilledButtonStyle(fill: Theme.Palette.danger))
            }

            Note(text: find.canFindWatch
                 ? "O relógio vibra e toca em tela cheia até você dispensar."
                 : "Disponível com o relógio conectado.")
        }
    }

    // MARK: Camera, contacts, notifications

    private var shortcutsSection: some View {
        let notifications = model.notifications
        return VStack(alignment: .leading, spacing: Theme.Spacing.label) {
            RowCard {
                Button {
                    model.camera.openFromApp()
                } label: {
                    Row(title: "Câmera do Crossbeat") {
                        RowValue(text: "Abrir", color: Theme.Palette.blueLight)
                    }
                }
                .buttonStyle(RowButtonStyle())
                .accessibilityHint("Abre a câmera do iPhone, controlada pelo relógio")

                RowDivider()

                NavigationLink {
                    ContactGroupView()
                } label: {
                    Row(title: "Contatos no relógio") {
                        HStack(spacing: Theme.Spacing.small) {
                            RowValue(text: contactsValue.text, color: contactsValue.color)
                            Image(systemName: "chevron.right")
                                .font(Theme.Typography.sectionLabel)
                                .foregroundStyle(Theme.Palette.textTertiary)
                                .accessibilityHidden(true)
                        }
                    }
                }
                .buttonStyle(RowButtonStyle())

                RowDivider()

                if notifications.isAuthorized {
                    Row(title: "Avisos no iPhone") {
                        RowValue(text: "Permitidos", color: Theme.Palette.success)
                    }
                    .accessibilityElement(children: .combine)
                } else if notifications.status == .notDetermined {
                    Button {
                        Task { await notifications.requestAuthorization() }
                    } label: {
                        Row(title: "Avisos no iPhone") {
                            RowValue(text: "Permitir", color: Theme.Palette.blueLight)
                        }
                    }
                    .buttonStyle(RowButtonStyle())
                    .accessibilityLabel("Permitir notificações do Crossbeat")
                } else {
                    Row(title: "Avisos no iPhone") {
                        RowValue(text: "Desligados", color: Theme.Palette.orange)
                    }
                    .accessibilityElement(children: .combine)
                }
            }

            if let message = model.camera.message, !model.camera.isPresented {
                Notice(kind: .warning, text: message)
                    .padding(.horizontal, Theme.Spacing.tight)
            }
            if !notifications.isAuthorized, notifications.status != .notDetermined {
                Notice(kind: .warning, text: "Notificações do Crossbeat desligadas. Mude em Ajustes > Crossbeat > Notificações.")
                    .padding(.horizontal, Theme.Spacing.tight)
            }
            if !notifications.isAuthorized {
                // The reason for the permission, shown while it is still to be granted.
                Note(text: "Os avisos servem para \"Ligar para…\", quando você toca num contato no relógio, e para avisar que o relógio procura o iPhone quando o som não pode tocar.")
            }

            Note(text: "Para fotografar com a Câmera da Apple, abra-a e dispare pelo relógio. A câmera do Crossbeat mostra o preview no relógio, tira a foto (na hora ou com timer) e troca de câmera; o iOS só a permite com o Crossbeat aberto na tela. As fotos vão para a Fototeca.")
        }
    }

    private var contactsValue: (text: String, color: Color) {
        let contacts = model.contacts
        if contacts.isAuthorized {
            switch contacts.selection {
            case .all: return ("Todos", Theme.Palette.textSecondary)
            case .group(_, let name): return (name, Theme.Palette.textSecondary)
            }
        }
        if contacts.authorization == .notDetermined { return ("Configurar", Theme.Palette.blueLight) }
        return ("Sem acesso", Theme.Palette.orange)
    }

    // MARK: Apps on the watch

    private var appsSection: some View {
        let filters = model.filters
        let muted = filters.apps.filter(\.muted).count
        return SectionBlock(
            title: "Apps no relógio",
            note: appsNote,
            accessory: {
                if muted > 0 {
                    Text(muted == 1 ? "1 silenciado" : "\(muted) silenciados")
                        .font(Theme.Typography.note)
                        .foregroundStyle(Theme.Palette.textSecondary)
                }
            },
            content: {
                RowCard {
                    if filters.apps.isEmpty {
                        Text("O relógio ainda não mandou a lista de apps. Ela aparece depois que chegarem notificações do iPhone ao relógio.")
                            .font(Theme.Typography.secondary)
                            .foregroundStyle(Theme.Palette.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.vertical, Theme.Spacing.item)
                    }
                    ForEach(filters.apps) { app in
                        if app.id != filters.apps.first?.id { RowDivider() }
                        Toggle(isOn: Binding(
                            get: { !app.muted },
                            set: { filters.setMuted(!$0, for: app.id) }
                        )) {
                            Text(app.name)
                                .font(Theme.Typography.row)
                                .foregroundStyle(Theme.Palette.pulse)
                        }
                        .tint(Theme.Palette.success)
                        .frame(minHeight: Theme.Size.row)
                        .disabled(!filters.canEdit)
                    }
                }
            }
        )
    }

    private var appsNote: String {
        let filters = model.filters
        var note = "Chamadas sempre aparecem. A lista vem dos apps que o relógio já viu."
        if filters.apps.isEmpty { return note }
        if !filters.canEdit {
            note += " Conecte o relógio para mudar. A lista também pode ser editada no próprio relógio."
        } else if filters.isAwaitingWatch {
            note += " Enviando ao relógio…"
        } else if let date = filters.catalogDate {
            note += " Lista do relógio de \(date.formatted(.dateTime.hour().minute())). Ela também pode ser editada no relógio."
        }
        return note
    }
}

/// Which contacts go to the watch: all of them or one group.
struct ContactGroupView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let contacts = model.contacts
        Screen(title: nil) {
            if contacts.isAuthorized {
                groupSection
                sendSection
            } else {
                accessCard
            }
            Note(text: "Os contatos só vão para o relógio, nunca para outro lugar. Contatos sem número não são enviados.")
        }
        .navigationTitle("Contatos no relógio")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var groupSection: some View {
        let contacts = model.contacts
        let options = [ContactsFeature.Selection.all]
            + contacts.groups.map { ContactsFeature.Selection.group(id: $0.id, name: $0.name) }
        return SectionBlock(title: "Grupo") {
            RowCard {
                ForEach(options, id: \.self) { option in
                    let isSelected = option == contacts.selection
                    if option != options.first { RowDivider() }
                    Button {
                        contacts.selection = option
                    } label: {
                        Row(title: option.label) {
                            if isSelected {
                                Image(systemName: "checkmark")
                                    .font(Theme.Typography.rowValue)
                                    .foregroundStyle(Theme.Palette.blueLight)
                                    .accessibilityHidden(true)
                            }
                        }
                    }
                    .buttonStyle(RowButtonStyle())
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                }
            }
        }
    }

    private var sendSection: some View {
        let contacts = model.contacts
        let canSend = model.session.supports(.contacts)
        return VStack(alignment: .leading, spacing: Theme.Spacing.label) {
            Button {
                Task { await contacts.sendToWatch() }
            } label: {
                Label("Enviar ao relógio", systemImage: "arrow.up.circle")
            }
            .buttonStyle(FilledButtonStyle())
            .disabled(!canSend)

            if let last = contacts.lastSent {
                Note(text: "Último envio: \(last.count) contatos, às \(last.date.formatted(.dateTime.hour().minute())).")
            } else if !canSend {
                Note(text: "Disponível com o relógio conectado.")
            }
        }
    }

    private var accessCard: some View {
        let contacts = model.contacts
        return Card {
            Text("O relógio mostra os contatos de um grupo que você escolher, com os números. Ao tocar num número no relógio, o iPhone mostra uma notificação que liga com um toque.")
                .font(Theme.Typography.secondary)
                .foregroundStyle(Theme.Palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            if contacts.authorization == .notDetermined {
                Button("Permitir acesso aos contatos") {
                    Task { await contacts.requestAccess() }
                }
                .buttonStyle(FilledButtonStyle())
            } else {
                Notice(kind: .warning, text: "Acesso aos contatos negado. Mude em Ajustes > Crossbeat > Contatos.")
            }
        }
    }
}
