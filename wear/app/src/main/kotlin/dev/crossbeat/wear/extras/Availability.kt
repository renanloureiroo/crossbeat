package dev.crossbeat.wear.extras

import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.wear.channel.ChannelState

/** Whether an extra can be used right now (FR-008: only when its capability was negotiated). */
enum class FeatureAvailability {
    AVAILABLE,

    /** No Crossbeat session with the iPhone (link down or handshake not finished). */
    OUT_OF_RANGE,

    /** Session is up, but the iPhone app did not announce the capability in its Hello. */
    NEEDS_UPDATE,
}

fun featureAvailability(state: ChannelState, capability: Capability): FeatureAvailability =
    when (state) {
        is ChannelState.Ready ->
            if (capability in state.capabilities) FeatureAvailability.AVAILABLE
            else FeatureAvailability.NEEDS_UPDATE
        else -> FeatureAvailability.OUT_OF_RANGE
    }

/** User-facing message for an unavailable feature, or null when it is available. */
fun FeatureAvailability.message(): String? = when (this) {
    FeatureAvailability.AVAILABLE -> null
    FeatureAvailability.OUT_OF_RANGE -> ExtrasText.OUT_OF_RANGE
    FeatureAvailability.NEEDS_UPDATE -> ExtrasText.NEEDS_UPDATE
}

/**
 * Capabilities the extras implement on the watch. The link layer (spec 002) must include them in
 * the watch's Hello, next to CAPABILITY_HEALTH.
 */
val EXTRAS_CAPABILITIES: Set<Capability> = setOf(
    Capability.CAPABILITY_FIND_DEVICE,
    Capability.CAPABILITY_CAMERA,
    Capability.CAPABILITY_CONTACTS,
    Capability.CAPABILITY_NOTIFICATION_FILTER,
)
