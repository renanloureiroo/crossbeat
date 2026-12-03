package dev.crossbeat.wear.ancs

/** One iPhone notification (spec 002, "Notificação do iPhone"). Memory only. */
data class IphoneNotification(
    val uid: Int,
    val category: AncsCategory,
    val flags: Int,
    val appId: String,
    val appName: String,
    val title: String,
    val subtitle: String,
    val message: String,
    val positiveLabel: String?,
    val negativeLabel: String?,
) {
    val isSilent: Boolean get() = flags and Ancs.FLAG_SILENT != 0
    val isPreExisting: Boolean get() = flags and Ancs.FLAG_PRE_EXISTING != 0
    val isIncomingCall: Boolean get() = category == AncsCategory.IncomingCall

    /** Vibrates only for new, non-silent notifications (FR-006, US2 scenario 5). */
    val alerts: Boolean get() = !isSilent && !isPreExisting
}

/** ANCS subscription state on the current link (FR-004, FR-013). */
enum class AncsStatus {
    /** No link, or the iPhone has no ANCS on this link. */
    Unavailable,

    /** Subscribing to Data Source and Notification Source. */
    Subscribing,

    /** Subscribed, waiting for the first event. */
    Waiting,

    /** Events are arriving: notification sharing is allowed. */
    Authorized,

    /** No event within 60 s of the bond, or the subscription was refused: ask the user to allow sharing. */
    NotAuthorized,
}
