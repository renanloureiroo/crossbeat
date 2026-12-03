import Foundation

/// Splits contacts into `ContactsList` pages (docs/protocolo.md, "Contatos").
public enum ContactsPaging {
    public static let pageSize = 20

    /// Contacts without a phone number are left out. The final page has `last = true`; an
    /// empty list still produces one empty page with `last = true`, so the watch clears its list.
    ///
    /// With `maxEncodedSize` (the largest Envelope one message can carry, see
    /// `Framing.maxPayloadSize`), a page whose Envelope is bigger is split in halves until it fits
    /// or holds a single contact.
    public static func pages(
        _ contacts: [Contact], pageSize: Int = ContactsPaging.pageSize, maxEncodedSize: Int? = nil
    ) -> [ContactsList] {
        precondition(pageSize > 0)
        let callable = contacts.filter { contact in
            contact.phones.contains { !$0.number.trimmingCharacters(in: .whitespaces).isEmpty }
        }
        guard !callable.isEmpty else { return [ContactsList(contacts: [], last: true)] }
        var groups: [ArraySlice<Contact>] = stride(from: 0, to: callable.count, by: pageSize).map { start in
            callable[start..<min(start + pageSize, callable.count)]
        }
        if let maxEncodedSize {
            groups = groups.flatMap { fit($0, maxEncodedSize: maxEncodedSize) }
        }
        return groups.enumerated().map { index, group in
            ContactsList(contacts: Array(group), last: index == groups.count - 1)
        }
    }

    private static func fit(_ group: ArraySlice<Contact>, maxEncodedSize: Int) -> [ArraySlice<Contact>] {
        let size = Envelope(body: .contactsList(ContactsList(contacts: Array(group), last: true))).serializedBytes().count
        guard size > maxEncodedSize, group.count > 1 else { return [group] }
        let middle = group.startIndex + group.count / 2
        return fit(group[..<middle], maxEncodedSize: maxEncodedSize) + fit(group[middle...], maxEncodedSize: maxEncodedSize)
    }
}
