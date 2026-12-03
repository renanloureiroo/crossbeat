package dev.crossbeat.wear.extras

/** What the "Buscar iPhone" tile shows (spec 006, FR-011). */
enum class FindPhoneTileState {
    /** The iPhone can be asked to ring: the big "Buscar iPhone" button. */
    Idle,

    /** The iPhone is ringing: the "Parar" button. */
    Ringing,

    /** No Crossbeat session with the iPhone, or the request could not be sent. */
    OutOfRange,

    /** The iPhone app is too old to ring. */
    NeedsUpdate,
}

/**
 * The tile state. Ringing wins, as on the screen: "Parar" must stay reachable even if the link
 * dropped meanwhile. [sendFailed] is a ring request made from the tile that did not go out.
 */
fun findPhoneTileState(
    availability: FeatureAvailability,
    ringing: Boolean,
    sendFailed: Boolean = false,
): FindPhoneTileState = when {
    ringing -> FindPhoneTileState.Ringing
    availability == FeatureAvailability.NEEDS_UPDATE -> FindPhoneTileState.NeedsUpdate
    availability == FeatureAvailability.OUT_OF_RANGE || sendFailed -> FindPhoneTileState.OutOfRange
    else -> FindPhoneTileState.Idle
}
