package dev.crossbeat.wear.link

import dev.crossbeat.wear.link.GattOperationQueue.Kind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class GattOperationQueueTest {
    private val a = UUID.randomUUID()
    private val b = UUID.randomUUID()

    @Test
    fun completesWithCallbackResult() = runTest {
        val q = GattOperationQueue()
        val r = async { q.execute(Kind.READ, a) { true } }
        runCurrent()
        assertTrue(q.complete(Kind.READ, a, 0, byteArrayOf(1, 1)))
        val result = r.await()
        assertTrue(result.ok)
        assertEquals(2, result.value.size)
    }

    @Test
    fun ignoresCallbacksForOtherOperations() = runTest {
        val q = GattOperationQueue()
        val r = async { q.execute(Kind.WRITE, a) { true } }
        runCurrent()
        assertFalse(q.complete(Kind.READ, a, 0))
        assertFalse(q.complete(Kind.WRITE, b, 0))
        assertTrue(q.complete(Kind.WRITE, a, 5))
        assertEquals(5, r.await().status)
    }

    @Test
    fun timesOutAfterTenSeconds() = runTest {
        val q = GattOperationQueue()
        val r = async { q.execute(Kind.DISCOVER, null) { true } }
        advanceTimeBy(9_999)
        assertFalse(r.isCompleted)
        advanceTimeBy(2)
        assertEquals(GattOperationQueue.STATUS_TIMEOUT, r.await().status)
    }

    @Test
    fun notStartedFailsImmediately() = runTest {
        val q = GattOperationQueue()
        assertEquals(GattOperationQueue.STATUS_NOT_STARTED, q.execute(Kind.MTU, null) { false }.status)
        assertEquals(GattOperationQueue.STATUS_NOT_STARTED, q.execute(Kind.MTU, null) { throw SecurityException() }.status)
    }

    @Test
    fun runsOneOperationAtATime() = runTest {
        val q = GattOperationQueue()
        val started = mutableListOf<String>()
        val first = async { q.execute(Kind.WRITE, a) { started += "first"; true } }
        val second = async { q.execute(Kind.WRITE, b) { started += "second"; true } }
        runCurrent()
        assertEquals(listOf("first"), started)
        q.complete(Kind.WRITE, a, 0)
        runCurrent()
        assertEquals(listOf("first", "second"), started)
        q.complete(Kind.WRITE, b, 0)
        assertTrue(first.await().ok)
        assertTrue(second.await().ok)
    }

    @Test
    fun closeFailsPendingAndLaterOperations() = runTest {
        val q = GattOperationQueue()
        val r = async { q.execute(Kind.READ, a) { true } }
        runCurrent()
        q.close()
        assertEquals(GattOperationQueue.STATUS_CLOSED, r.await().status)
        assertEquals(GattOperationQueue.STATUS_CLOSED, q.execute(Kind.READ, a) { true }.status)
    }
}
