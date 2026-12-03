package dev.crossbeat.probe.link

import android.util.Log
import dev.crossbeat.probe.ProbeState
import dev.crossbeat.probe.log.EventLog
import kotlinx.coroutines.flow.StateFlow

/** data-model.md → Link com o iPhone.state */
enum class LinkState(val wire: String) {
    IDLE("idle"),
    SEEKING("seeking"),
    CONNECTED("connected"),
    BONDING("bonding"),
    READY("ready"),
    BOND_LOST("bond_lost"),
}

/** Link role of the watch in the current connection. */
enum class LinkRole(val wire: String) { PERIPHERAL("peripheral"), CENTRAL("central") }

data class LinkSnapshot(
    val state: LinkState = LinkState.IDLE,
    val since: Long = System.currentTimeMillis(),
    val topology: String = "none",
    val strategy: String = "none",
    val role: LinkRole? = null,
)

/**
 * Link state machine (data-model.md → Link com o iPhone). Every transition that the
 * contract defines writes its event (contracts/event-log.md → Link).
 * Not thread-safe: call only from the link handler thread.
 */
class LinkStateMachine {
    private val _snapshot = ProbeState.link
    val snapshot: StateFlow<LinkSnapshot> = _snapshot
    val state: LinkState get() = _snapshot.value.state

    private fun move(to: LinkState, role: LinkRole? = _snapshot.value.role) {
        val cur = _snapshot.value
        if (!allowed(cur.state, to)) {
            Log.w(EventLog.TAG, "unexpected transition ${cur.state.wire} -> ${to.wire}")
        }
        _snapshot.value = cur.copy(state = to, since = System.currentTimeMillis(), role = role)
    }

    private fun allowed(from: LinkState, to: LinkState): Boolean = when (from) {
        LinkState.IDLE -> to == LinkState.SEEKING
        LinkState.SEEKING -> to in setOf(LinkState.CONNECTED, LinkState.BOND_LOST, LinkState.IDLE, LinkState.SEEKING)
        LinkState.CONNECTED -> to in setOf(LinkState.BONDING, LinkState.READY, LinkState.SEEKING, LinkState.IDLE, LinkState.BOND_LOST)
        LinkState.BONDING -> to in setOf(LinkState.CONNECTED, LinkState.SEEKING, LinkState.IDLE, LinkState.BOND_LOST)
        LinkState.READY -> to in setOf(LinkState.SEEKING, LinkState.BOND_LOST, LinkState.IDLE)
        LinkState.BOND_LOST -> to in setOf(LinkState.IDLE, LinkState.SEEKING)
    }

    fun configure(topology: String, strategy: String) {
        _snapshot.value = _snapshot.value.copy(topology = topology, strategy = strategy)
    }

    val strategy: String get() = _snapshot.value.strategy

    fun seeking(role: LinkRole) {
        move(LinkState.SEEKING, role)
        EventLog.write("link_seeking", mapOf("strategy" to strategy, "role" to role.wire))
    }

    fun connected(role: LinkRole) {
        move(LinkState.CONNECTED, role)
        EventLog.write("link_connected", mapOf("role" to role.wire, "strategy" to strategy))
    }

    /** bond_state events are written by [BondManager]. */
    fun bonding() = move(LinkState.BONDING)

    fun bonded() = move(LinkState.CONNECTED)

    fun ready(mtu: Int) {
        move(LinkState.READY)
        EventLog.write(
            "link_ready",
            mapOf("role" to _snapshot.value.role?.wire, "strategy" to strategy, "mtu" to mtu),
        )
    }

    /**
     * The link dropped or was closed. Writes `link_down` only when there was a connection
     * (connected, bonding or ready), and leaves the machine in `seeking`; the
     * reconnector writes `link_seeking` when it actually starts looking again.
     */
    fun down(reason: String?) {
        val from = state
        if (from !in setOf(LinkState.CONNECTED, LinkState.BONDING, LinkState.READY)) return
        EventLog.write(
            "link_down",
            mapOf("from" to from.wire, "reason" to (reason ?: ""), "role" to _snapshot.value.role?.wire, "strategy" to strategy),
        )
        move(LinkState.SEEKING)
    }

    fun bondLost() {
        if (state == LinkState.BOND_LOST) return
        move(LinkState.BOND_LOST)
        EventLog.write("bond_lost")
    }

    /** The developer stopped the link. */
    fun idle(reason: String = "user-stop") {
        if (state == LinkState.IDLE) return
        down(reason)
        move(LinkState.IDLE, role = null)
    }
}
