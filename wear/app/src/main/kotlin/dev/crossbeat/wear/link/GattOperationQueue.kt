package dev.crossbeat.wear.link

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Serial GATT operation queue. Android accepts one outstanding GATT operation per connection,
 * so every MTU request, discovery, read, write and descriptor write goes through [execute],
 * which waits for the matching callback ([complete]) or gives up after [timeoutMs].
 *
 * Thread-safe: callers may suspend from any dispatcher; callbacks may arrive on any thread.
 * Pure Kotlin (no Android types) so it is unit tested on the JVM.
 */
class GattOperationQueue(private val timeoutMs: Long = DEFAULT_TIMEOUT_MS) {
    enum class Kind { MTU, DISCOVER, READ, WRITE, DESCRIPTOR_WRITE }

    /** Result of one operation. [status] is the GATT status or one of the negative codes below. */
    class Result(val status: Int, val value: ByteArray = EMPTY) {
        val ok: Boolean get() = status == STATUS_SUCCESS
        override fun toString(): String = "Result(status=$status, size=${value.size})"
    }

    private class Pending(val kind: Kind, val key: UUID?, val deferred: CompletableDeferred<Result>)

    private val mutex = Mutex()
    private val lock = Any()
    private var current: Pending? = null

    @Volatile
    private var closed = false

    val isClosed: Boolean get() = closed

    /**
     * Runs one operation. [start] issues the Android call and returns whether it was accepted.
     * [key] identifies the characteristic (or null for MTU/discovery) so a stray callback for
     * another characteristic does not complete this operation.
     */
    suspend fun execute(kind: Kind, key: UUID?, start: () -> Boolean): Result = mutex.withLock {
        if (closed) return@withLock Result(STATUS_CLOSED)
        val deferred = CompletableDeferred<Result>()
        val pending = Pending(kind, key, deferred)
        synchronized(lock) { current = pending }
        val started = try {
            start()
        } catch (_: SecurityException) {
            false
        }
        if (!started) {
            clear(pending)
            return@withLock Result(STATUS_NOT_STARTED)
        }
        val result = withTimeoutOrNull(timeoutMs) { deferred.await() } ?: Result(STATUS_TIMEOUT)
        clear(pending)
        result
    }

    /** Completes the operation in flight if it matches. Returns false for unsolicited callbacks. */
    fun complete(kind: Kind, key: UUID?, status: Int, value: ByteArray = EMPTY): Boolean {
        val pending = synchronized(lock) {
            val p = current ?: return false
            if (p.kind != kind) return false
            if (p.key != null && key != null && p.key != key) return false
            current = null
            p
        }
        return pending.deferred.complete(Result(status, value))
    }

    /** Fails the operation in flight and every later one. Idempotent. */
    fun close() {
        closed = true
        val pending = synchronized(lock) { current.also { current = null } }
        pending?.deferred?.complete(Result(STATUS_CLOSED))
    }

    private fun clear(pending: Pending) {
        synchronized(lock) { if (current === pending) current = null }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS: Long = 10_000
        const val STATUS_SUCCESS = 0
        const val STATUS_TIMEOUT = -1
        const val STATUS_NOT_STARTED = -2
        const val STATUS_CLOSED = -3
        val EMPTY = ByteArray(0)
    }
}
