@preconcurrency import Contacts
import CrossbeatProtocol
import Foundation

/// Contacts on the watch (spec 005, US4). The user picks a group (or all contacts, up to 200);
/// `ContactsRequest` gets that list in `ContactsList` pages. `CallContact` posts a local
/// notification "Ligar para <nome>" that opens `tel:` when tapped (iOS does not let a background
/// app dial). Contact data is never logged and never leaves the iPhone except to the watch.
@MainActor
@Observable
final class ContactsFeature {
    enum Selection: Codable, Hashable, Sendable {
        case all
        case group(id: String, name: String)

        var label: String {
            switch self {
            case .all: "Todos (até \(ContactsFeature.maxContacts))"
            case .group(_, let name): name
            }
        }
    }

    struct Group: Identifiable, Hashable, Sendable {
        let id: String
        let name: String
    }

    nonisolated static let maxContacts = 200
    private static let selectionKey = "contacts.selection"

    var selection: Selection {
        didSet {
            guard selection != oldValue else { return }
            save()
            Task { await sendToWatch() }
        }
    }

    private(set) var groups: [Group] = []
    private(set) var authorization: CNAuthorizationStatus
    private(set) var lastSent: (date: Date, count: Int)?

    @ObservationIgnored private let session: Session
    @ObservationIgnored private let notifications: LocalNotifications
    @ObservationIgnored private let defaults: UserDefaults
    /// Names of the contacts last sent, for "Ligar para <nome>". Memory only.
    @ObservationIgnored private var names: [String: String] = [:]

    init(session: Session, notifications: LocalNotifications, defaults: UserDefaults = .standard) {
        self.session = session
        self.notifications = notifications
        self.defaults = defaults
        #if DEBUG
        if DemoMode.isActive {
            // Demo mode: access granted and one group chosen, without asking Contacts.
            let group = Group(id: "demo-family", name: "Família")
            authorization = .authorized
            groups = [group, Group(id: "demo-work", name: "Trabalho")]
            selection = .group(id: group.id, name: group.name)
            return
        }
        #endif
        authorization = CNContactStore.authorizationStatus(for: .contacts)
        if let data = defaults.data(forKey: Self.selectionKey),
           let stored = try? JSONDecoder().decode(Selection.self, from: data) {
            selection = stored
        } else {
            selection = .all
        }
    }

    var isAuthorized: Bool {
        if authorization == .authorized { return true }
        if #available(iOS 18.0, *), authorization == .limited { return true }
        return false
    }

    func refresh() async {
        #if DEBUG
        if DemoMode.isActive { return }
        #endif
        authorization = CNContactStore.authorizationStatus(for: .contacts)
        guard isAuthorized else { return }
        groups = await Task.detached(priority: .userInitiated) { Self.loadGroups() }.value
        if case .group(let id, _) = selection, !groups.contains(where: { $0.id == id }) {
            selection = .all
        }
    }

    func requestAccess() async {
        #if DEBUG
        if DemoMode.isActive { return }
        #endif
        _ = try? await CNContactStore().requestAccess(for: .contacts)
        await refresh()
        await sendToWatch()
    }

    // MARK: Watch

    /// Answers `ContactsRequest` (or pushes the list after the group changes).
    func sendToWatch(peer: UUID? = nil) async {
        #if DEBUG
        if DemoMode.isActive { return }  // the demo never reads the contacts
        #endif
        guard let target = peer ?? session.watch?.id, session.supports(.contacts) || peer != nil else { return }
        let contacts: [Contact]
        if isAuthorized {
            let selection = selection
            contacts = await Task.detached(priority: .userInitiated) {
                Self.loadContacts(selection: selection, limit: Self.maxContacts)
            }.value
        } else {
            contacts = []
        }
        names = Dictionary(contacts.map { ($0.id, $0.displayName) }, uniquingKeysWith: { first, _ in first })
        let pages = ContactsPaging.pages(contacts, maxEncodedSize: session.maxPayloadSize(for: target))
        for page in pages {
            guard session.reply(.contactsList(page), to: target) else { return }
        }
        lastSent = (Date(), pages.reduce(0) { $0 + $1.contacts.count })
    }

    /// `CallContact`: a notification that starts the call when tapped.
    func handleCall(_ call: CallContact) async {
        #if DEBUG
        if DemoMode.isActive { return }
        #endif
        guard LocalNotifications.telURL(for: call.number) != nil else { return }
        if !notifications.isAuthorized { await notifications.refresh() }
        var name = names[call.contactId]
        if name == nil, isAuthorized {
            let id = call.contactId
            name = await Task.detached { Self.loadName(id: id) }.value
        }
        await notifications.post(
            id: "call-\(call.contactId)",
            title: "Ligar para \(name ?? call.number)",
            body: "\(call.number) · toque para ligar",
            userInfo: [LocalNotifications.telKey: call.number]
        )
    }

    private func save() {
        if let data = try? JSONEncoder().encode(selection) {
            defaults.set(data, forKey: Self.selectionKey)
        }
    }

    // MARK: Contacts framework (off the main actor)

    private nonisolated static var keys: [CNKeyDescriptor] {
        [
            CNContactIdentifierKey as CNKeyDescriptor,
            CNContactPhoneNumbersKey as CNKeyDescriptor,
            CNContactOrganizationNameKey as CNKeyDescriptor,
            CNContactFormatter.descriptorForRequiredKeys(for: .fullName),
        ]
    }

    private nonisolated static func loadGroups() -> [Group] {
        let groups = (try? CNContactStore().groups(matching: nil)) ?? []
        return groups.map { Group(id: $0.identifier, name: $0.name) }
            .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }

    private nonisolated static func loadContacts(selection: Selection, limit: Int) -> [Contact] {
        let request = CNContactFetchRequest(keysToFetch: keys)
        request.sortOrder = .userDefault
        if case .group(let id, _) = selection {
            request.predicate = CNContact.predicateForContactsInGroup(withIdentifier: id)
        }
        var result: [Contact] = []
        try? CNContactStore().enumerateContacts(with: request) { contact, stop in
            let phones = contact.phoneNumbers.compactMap { labeled -> PhoneNumber? in
                let number = labeled.value.stringValue
                guard !number.isEmpty else { return nil }
                let label = labeled.label.map { CNLabeledValue<CNPhoneNumber>.localizedString(forLabel: $0) } ?? ""
                return PhoneNumber(label: label, number: number)
            }
            guard !phones.isEmpty else { return }
            result.append(Contact(id: contact.identifier, displayName: displayName(contact, fallback: phones[0].number), phones: phones))
            if result.count >= limit { stop.pointee = true }
        }
        return result
    }

    private nonisolated static func loadName(id: String) -> String? {
        guard let contact = try? CNContactStore().unifiedContact(withIdentifier: id, keysToFetch: keys) else { return nil }
        return displayName(contact, fallback: nil)
    }

    private nonisolated static func displayName(_ contact: CNContact, fallback: String?) -> String {
        if let name = CNContactFormatter.string(from: contact, style: .fullName), !name.isEmpty { return name }
        if !contact.organizationName.isEmpty { return contact.organizationName }
        return fallback ?? ""
    }
}
