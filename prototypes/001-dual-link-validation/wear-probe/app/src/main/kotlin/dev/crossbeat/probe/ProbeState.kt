package dev.crossbeat.probe

import dev.crossbeat.probe.link.LinkSnapshot
import kotlinx.coroutines.flow.MutableStateFlow

/** Process-wide state shared by the service (writer) and the screen (reader). */
object ProbeState {
    val link = MutableStateFlow(LinkSnapshot())

    /** `connected`, `disconnected` or `unknown` until the first ACL event. */
    val companion = MutableStateFlow("unknown")
}
