package dev.crossbeat.wear.notify

import dev.crossbeat.wear.ancs.AncsCategory
import dev.crossbeat.wear.ancs.IphoneNotification

/** Which system notification style shows an iPhone notification (spec 006, FR-010). */
enum class NotificationKind {
    /** `CallStyle`: an incoming call, with the system Answer and Decline buttons. */
    Call,

    /** `MessagingStyle`: a message of a conversation app, with the sender and the text. */
    Conversation,

    /** Everything else: title and expandable text. */
    Regular,
}

/**
 * ANCS has no "message" flag: conversation apps use the Social category, with the sender in the
 * title. A Social notification without a sender or without any text is shown as a regular one.
 */
fun notificationKindOf(n: IphoneNotification): NotificationKind = when {
    n.isIncomingCall -> NotificationKind.Call
    n.category == AncsCategory.Social && n.title.isNotBlank() && messageBodyOf(n).isNotBlank() -> NotificationKind.Conversation
    else -> NotificationKind.Regular
}

/** The text of a notification: the ANCS subtitle and message, one per line. */
fun messageBodyOf(n: IphoneNotification): String =
    listOf(n.subtitle, n.message).filter { it.isNotBlank() }.joinToString("\n")
