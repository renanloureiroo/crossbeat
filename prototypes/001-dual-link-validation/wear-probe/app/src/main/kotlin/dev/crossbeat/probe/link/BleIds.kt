package dev.crossbeat.probe.link

import java.util.UUID

/**
 * Identifiers from contracts/ble-link.md. The prototype UUIDs are throwaway:
 * they are NOT the Crossbeat GATT service and do not belong in protocol/.
 */
object BleIds {
    val ANCS_SERVICE: UUID = UUID.fromString("7905F431-B5CE-4E99-A40F-4B1E122D00D0")
    val ANCS_NOTIFICATION_SOURCE: UUID = UUID.fromString("9FBF120D-6301-42D9-8C58-25E699A21DBD")
    val ANCS_CONTROL_POINT: UUID = UUID.fromString("69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9")
    val ANCS_DATA_SOURCE: UUID = UUID.fromString("22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB")

    val PROBE_SERVICE: UUID = UUID.fromString("770A5C81-DF05-4EFE-96F2-D8C42C46197B")
    val PROBE_INFO: UUID = UUID.fromString("2B005D3B-EF8C-4FF7-B357-EC0263CCC5D2")

    val GATT_SERVICE: UUID = UUID.fromString("00001801-0000-1000-8000-00805F9B34FB")
    val SERVICE_CHANGED: UUID = UUID.fromString("00002A05-0000-1000-8000-00805F9B34FB")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

    /** Apple company identifier, for the b-scan variant (research.md R4, R7). */
    const val APPLE_COMPANY_ID = 0x004C

    const val IOS_PROBE_APP_ID = "dev.crossbeat.probe"
    const val ADVERTISED_NAME = "CB-Probe"
}
