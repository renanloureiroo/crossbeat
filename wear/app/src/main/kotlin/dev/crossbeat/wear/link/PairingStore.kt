package dev.crossbeat.wear.link

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The paired iPhone (spec 002, "iPhone pareado"). */
data class PairedIphone(
    val address: String,
    val name: String,
    val pairedAt: Long,
    /** The bond is gone on one side: do not reconnect until the user pairs again. */
    val bondLost: Boolean,
    /** At least one ANCS event arrived since pairing, so notification sharing was allowed. */
    val ancsSeen: Boolean,
)

/** DataStore of the paired iPhone. Holds no notification content. */
class PairingStore(context: Context) {
    private val store: DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("pairing") }

    val paired: Flow<PairedIphone?> = store.data.map { p ->
        val address = p[ADDRESS] ?: return@map null
        PairedIphone(
            address = address,
            name = p[NAME] ?: "",
            pairedAt = p[PAIRED_AT] ?: 0L,
            bondLost = p[BOND_LOST] ?: false,
            ancsSeen = p[ANCS_SEEN] ?: false,
        )
    }

    suspend fun current(): PairedIphone? = paired.first()

    suspend fun save(address: String, name: String, pairedAt: Long) {
        store.edit {
            it.clear()
            it[ADDRESS] = address
            it[NAME] = name
            it[PAIRED_AT] = pairedAt
        }
    }

    suspend fun updateAddress(address: String) {
        store.edit { if (it[ADDRESS] != null) it[ADDRESS] = address }
    }

    suspend fun markBondLost() {
        store.edit { if (it[ADDRESS] != null) it[BOND_LOST] = true }
    }

    suspend fun markAncsSeen() {
        store.edit { if (it[ADDRESS] != null && it[ANCS_SEEN] != true) it[ANCS_SEEN] = true }
    }

    suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val ADDRESS = stringPreferencesKey("address")
        val NAME = stringPreferencesKey("name")
        val PAIRED_AT = longPreferencesKey("paired_at")
        val BOND_LOST = booleanPreferencesKey("bond_lost")
        val ANCS_SEEN = booleanPreferencesKey("ancs_seen")
    }
}
