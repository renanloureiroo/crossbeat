package dev.crossbeat.wear.link

/** State of the link with the iPhone (spec 002, "Estado do link"). */
sealed interface LinkState {
    /** No iPhone paired. [lastError] explains why the last pairing attempt ended, if it failed. */
    data class NotPaired(val lastError: PairingError? = null) : LinkState

    /** Pairing: GATT connection and bond with the chosen iPhone. */
    data class Pairing(val name: String) : LinkState

    /** Paired; the GATT connection is being opened or set up. */
    data object Connecting : LinkState

    /** Link up: services discovered and subscriptions done. */
    data class Connected(val since: Long) : LinkState

    /** Paired, waiting for the iPhone (autoConnect pending or backing off). */
    data class Disconnected(val since: Long, val bluetoothOff: Boolean = false) : LinkState

    /** The bond is gone on one side; the watch stopped reconnecting and needs a new pairing. */
    data object BondLost : LinkState
}

enum class PairingError {
    /** The user declined on the iPhone, or pairing timed out. */
    Rejected,

    /** The connection dropped or could not be opened during pairing. */
    ConnectionFailed,
}

fun LinkState.summary(): LinkSummary = when (this) {
    is LinkState.NotPaired, LinkState.BondLost -> LinkSummary.NOT_PAIRED
    is LinkState.Pairing, LinkState.Connecting -> LinkSummary.CONNECTING
    is LinkState.Connected -> LinkSummary.CONNECTED
    is LinkState.Disconnected -> LinkSummary.DISCONNECTED
}

/** True when a paired iPhone exists and the link should be kept up by [LinkService]. */
val LinkState.keepsService: Boolean
    get() = this is LinkState.Pairing || this == LinkState.Connecting ||
        this is LinkState.Connected || this is LinkState.Disconnected
