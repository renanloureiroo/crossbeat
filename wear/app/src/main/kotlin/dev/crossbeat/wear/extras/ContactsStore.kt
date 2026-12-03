package dev.crossbeat.wear.extras

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.crossbeat.protocol.v1.Contact
import dev.crossbeat.protocol.v1.ContactsList
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Collects [ContactsList] pages until the one with `last = true` (docs/protocolo.md, "Contatos").
 * Not thread-safe; the caller serializes access.
 */
class ContactsAccumulator(private val maxContacts: Int = MAX_CONTACTS) {
    private val pending = mutableListOf<Contact>()
    private val ids = mutableSetOf<String>()

    /** Returns the complete list when [page] is the last one, or null while pages are missing. */
    fun add(page: ContactsList): List<Contact>? {
        for (contact in page.contacts) {
            if (pending.size >= maxContacts) break
            val phones = contact.phones.filter { it.number.isNotBlank() }
            if (phones.isEmpty()) continue // a contact without a number is useless on the watch
            if (!ids.add(contact.id)) continue // duplicate id (ids are list keys and CallContact targets)
            pending += if (phones.size == contact.phones.size) contact else contact.copy(phones = phones)
        }
        if (!page.last) return null
        val result = pending.toList()
        reset()
        return result
    }

    /** Drops an incomplete reply (the link dropped in the middle). */
    fun reset() {
        pending.clear()
        ids.clear()
    }

    companion object {
        /** The iOS app sends at most 200 ("Todos"); keep headroom without unbounded growth. */
        const val MAX_CONTACTS = 500
    }
}

/** Persistence format: base64 of an encoded [ContactsList]. */
object ContactsCodec {
    fun encode(contacts: List<Contact>): String =
        Base64.getEncoder().encodeToString(ContactsList(contacts = contacts, last = true).encode())

    fun decode(encoded: String?): List<Contact> {
        if (encoded.isNullOrEmpty()) return emptyList()
        return runCatching { ContactsList.ADAPTER.decode(Base64.getDecoder().decode(encoded)).contacts }
            .getOrDefault(emptyList())
    }
}

/** Turns CNLabeledValue raw labels ("_$!<Mobile>!$_") into something readable. */
fun displayPhoneLabel(label: String): String {
    val raw = label.removePrefix("_\$!<").removeSuffix(">!\$_").trim()
    return when (raw.lowercase()) {
        "mobile" -> "Celular"
        "home" -> "Casa"
        "work" -> "Trabalho"
        "main" -> "Principal"
        "iphone" -> "iPhone"
        "homefax" -> "Fax de casa"
        "workfax" -> "Fax do trabalho"
        "pager" -> "Pager"
        "other" -> "Outro"
        else -> raw
    }
}

/** Last complete contact list received from the iPhone (memory + DataStore, FR-005). */
object ContactsStore {
    private const val TAG = "ContactsStore"
    private val CONTACTS = stringPreferencesKey("contacts")

    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts

    /** Incremented every time a fresh list arrives in this process (not persisted). */
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version

    private val mutex = Mutex()
    @Volatile private var store: DataStore<Preferences>? = null

    fun init(context: Context, scope: CoroutineScope) {
        if (store != null) return
        val dataStore = context.applicationContext.contactsDataStore
        store = dataStore
        scope.launch {
            try {
                val cached = ContactsCodec.decode(dataStore.data.first()[CONTACTS])
                mutex.withLock { if (_version.value == 0L) _contacts.value = cached }
            } catch (e: Exception) {
                Log.w(TAG, "Could not load contacts", e)
            }
        }
    }

    suspend fun replace(contacts: List<Contact>) {
        mutex.withLock {
            _contacts.value = contacts
            _version.value += 1
        }
        try {
            store?.edit { it[CONTACTS] = ContactsCodec.encode(contacts) }
        } catch (e: Exception) {
            Log.w(TAG, "Could not save contacts", e)
        }
    }
}
