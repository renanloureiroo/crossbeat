package dev.crossbeat.wear.channel

import dev.crossbeat.protocol.v1.Capability
import dev.crossbeat.protocol.v1.Envelope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Contract between the link layer (spec 002) and the features that talk to the Crossbeat iOS app
 * (health, spec 003; extras, spec 005). Docs: docs/protocolo.md.
 */
interface CrossbeatChannel {
    /** Current state of the Crossbeat service session. */
    val state: StateFlow<ChannelState>

    /** Every Envelope received from the iPhone, already reassembled and decoded. */
    val incoming: SharedFlow<Envelope>

    /**
     * Frames and writes [envelope] to the `rx` characteristic. Suspends until every frame was
     * written. Returns false if there is no [ChannelState.Ready] session or the write failed.
     * [Envelope.protocol_version] is filled in by the implementation.
     */
    suspend fun send(envelope: Envelope): Boolean
}

sealed interface ChannelState {
    /** No link with the iPhone, or the link has no Crossbeat service (ANCS/AMS may still work). */
    data object Unavailable : ChannelState

    /** Link up, handshake in progress. */
    data object Handshaking : ChannelState

    /** Hello exchanged. [capabilities] is the intersection of both sides. */
    data class Ready(
        val peerName: String,
        val peerAppVersion: String,
        val capabilities: Set<Capability>,
    ) : ChannelState
}
