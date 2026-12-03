package dev.crossbeat.wear.extras

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

// One DataStore per concern. The delegates guarantee a single instance per process.
// Everything stays on the watch (constitution: no server, no telemetry).

internal val Context.appFilterDataStore: DataStore<Preferences> by preferencesDataStore("extras_app_filter")
internal val Context.contactsDataStore: DataStore<Preferences> by preferencesDataStore("extras_contacts")
internal val Context.peerStatusDataStore: DataStore<Preferences> by preferencesDataStore("extras_peer_status")
