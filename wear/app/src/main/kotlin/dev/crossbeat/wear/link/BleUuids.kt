package dev.crossbeat.wear.link

import java.util.UUID

/** GATT identifiers used by the watch (docs/protocolo.md, "Serviços usados"). */
object BleUuids {
    /** Client Characteristic Configuration descriptor. */
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // ANCS
    val ANCS_SERVICE: UUID = UUID.fromString("7905F431-B5CE-4E99-A40F-4B1E122D00D0")
    val ANCS_NOTIFICATION_SOURCE: UUID = UUID.fromString("9FBF120D-6301-42D9-8C58-25E699A21DBD")
    val ANCS_CONTROL_POINT: UUID = UUID.fromString("69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9")
    val ANCS_DATA_SOURCE: UUID = UUID.fromString("22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB")

    // AMS
    val AMS_SERVICE: UUID = UUID.fromString("89D3502B-0F36-433A-8EF4-C502AD55F8DC")
    val AMS_REMOTE_COMMAND: UUID = UUID.fromString("9B3C81D8-57B1-4A8A-B8DF-0E56F7CA51C2")
    val AMS_ENTITY_UPDATE: UUID = UUID.fromString("2F7CABCE-808D-411F-9A0C-BB92BA96C102")
    val AMS_ENTITY_ATTRIBUTE: UUID = UUID.fromString("C6B2F38C-23AB-46D8-A6AB-A3A870BBD5D7")

    // Crossbeat service (advertised by the iOS app, ADR 0005)
    val CROSSBEAT_SERVICE: UUID = UUID.fromString("C7B30001-0B7E-4F43-8F70-F8D479D5034E")
    val CROSSBEAT_RX: UUID = UUID.fromString("C7B30002-0B7E-4F43-8F70-F8D479D5034E")
    val CROSSBEAT_TX: UUID = UUID.fromString("C7B30003-0B7E-4F43-8F70-F8D479D5034E")
    val CROSSBEAT_INFO: UUID = UUID.fromString("C7B30004-0B7E-4F43-8F70-F8D479D5034E")
}

/** Log tag of the whole app. Logs carry ids, states and categories only, never notification content. */
const val TAG = "Crossbeat"
