package dev.crossbeat.wear.extras

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ScreenScaffold
import dev.crossbeat.protocol.v1.CallContact
import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Contact
import dev.crossbeat.protocol.v1.ContactsRequest
import dev.crossbeat.protocol.v1.Envelope
import dev.crossbeat.wear.R
import dev.crossbeat.wear.ui.Chip
import dev.crossbeat.wear.ui.ChipStyle
import dev.crossbeat.wear.ui.theme.CrossbeatColors
import kotlinx.coroutines.launch

/**
 * Contacts (spec 005, US4). Opening the screen asks the iPhone for the list; the cached list is
 * shown until a fresh one arrives. Tapping a number sends CallContact, and the iPhone shows a
 * notification that starts the call (iOS does not let a background app dial).
 */
@Composable
fun ContactsScreen() {
    val channelState by ExtrasModule.channelState.collectAsStateWithLifecycle()
    val availability = featureAvailability(channelState, Capability.CAPABILITY_CONTACTS)
    val available = availability == FeatureAvailability.AVAILABLE
    val contacts by ContactsStore.contacts.collectAsStateWithLifecycle()
    val version by ContactsStore.version.collectAsStateWithLifecycle()
    var requestedAtVersion by remember { mutableStateOf<Long?>(null) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var calledName by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(available) {
        if (!available) return@LaunchedEffect
        val current = ContactsStore.version.value
        if (ExtrasModule.send(Envelope(contacts_request = ContactsRequest()))) requestedAtVersion = current
    }

    val selected = contacts.firstOrNull { it.id == selectedId }
    BackHandler(enabled = calledName != null || selected != null) {
        if (calledName != null) calledName = null else selectedId = null
    }

    val listState = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
            when {
                calledName != null -> {
                    item { ExtrasHeader(calledName.orEmpty()) }
                    item { ExtrasNotice(ExtrasText.CONTACTS_CHECK_PHONE) }
                    item {
                        Chip(
                            label = ExtrasText.CONTACTS_OK,
                            onClick = {
                                calledName = null
                                selectedId = null
                            },
                            centered = true,
                        )
                    }
                }
                selected != null -> {
                    item { ExtrasHeader(selected.display_name) }
                    items(selected.phones) { phone ->
                        Chip(
                            label = phone.number,
                            onClick = {
                                error = null
                                scope.launch {
                                    val sent = ExtrasModule.send(
                                        Envelope(call_contact = CallContact(contact_id = selected.id, number = phone.number)),
                                    )
                                    if (sent) calledName = selected.display_name else error = ExtrasText.SEND_FAILED
                                }
                            },
                            style = ChipStyle.Primary,
                            icon = R.drawable.ic_phone,
                            secondaryLabel = displayPhoneLabel(phone.label).takeIf { it.isNotEmpty() },
                            enabled = available,
                            labelMaxLines = 1,
                        )
                    }
                    val notice = availability.message() ?: error
                    if (notice != null) item { ExtrasNotice(notice) }
                }
                else -> {
                    item { ExtrasHeader(ExtrasText.CONTACTS_TITLE) }
                    val notice = availability.message()
                        ?: ExtrasText.CONTACTS_UPDATING.takeIf { requestedAtVersion != null && version == requestedAtVersion }
                    if (notice != null) item { ExtrasNotice(notice) }
                    if (contacts.isEmpty() && requestedAtVersion?.let { version > it } != false) {
                        item { ExtrasNotice(ExtrasText.CONTACTS_EMPTY) }
                    }
                    items(contacts, key = { it.id }) { contact ->
                        ContactRow(contact, onClick = { selectedId = contact.id })
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactRow(contact: Contact, onClick: () -> Unit) {
    Chip(
        label = contact.display_name,
        onClick = onClick,
        icon = R.drawable.ic_menu_contacts,
        iconTint = CrossbeatColors.Blue,
    )
}
