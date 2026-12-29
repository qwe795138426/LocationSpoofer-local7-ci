package com.vincenthzr.locationspoofer.data.model

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class RouteSaveTest {
    private val points = listOf(RoutePoint(1.0, 2.0, 3.0), RoutePoint(4.0, 5.0))

    @Test fun completionWaitsForInsertAndRepeatedSignalsWriteOnce() = runBlocking {
        val request = RouteSave(points)
        val gate = CompletableDeferred<Unit>()
        var writes = 0
        val insert: suspend (String, List<RoutePoint>) -> Unit = { _, _ -> writes++; gate.await() }
        val first = launch(start = CoroutineStart.UNDISPATCHED) { request.submit("route", insert) }
        assertEquals(RouteSaveStatus.SAVING, request.state.value)
        withTimeout(1000) { request.submit("route", insert) }
        assertEquals(1, writes)
        gate.complete(Unit)
        first.join()
        assertEquals(RouteSaveStatus.SAVED, request.state.value)
        request.submit("route", insert)
        assertEquals(1, writes)
    }

    @Test fun failedInsertCanRetryWithTheOriginalDraft() = runBlocking {
        val draft = points.toMutableList()
        val request = RouteSave(draft)
        request.submit("route") { _, _ -> throw IllegalStateException("synthetic failure") }
        assertEquals(RouteSaveStatus.FAILED, request.state.value)
        draft.clear()
        request.submit("route") { name, saved ->
            assertEquals("route", name)
            assertEquals(points, saved)
        }
        assertEquals(RouteSaveStatus.SAVED, request.state.value)
    }

    @Test fun blankNameDoesNotWrite() = runBlocking {
        val request = RouteSave(points)
        request.submit("  ") { _, _ -> fail("unexpected insert") }
        assertEquals(RouteSaveStatus.EDITING, request.state.value)
    }

    @Test fun cancellationAfterInsertionBeginsHasUncertainRecoverableState() = runBlocking {
        val request = RouteSave(points)
        val error = runCatching { request.submit("route") { _, _ -> throw CancellationException() } }.exceptionOrNull()
        assertTrue(error is CancellationException)
        assertEquals(RouteSaveStatus.UNCERTAIN, request.state.value)
        assertFalse(request.state.value.editable)
        assertTrue(request.state.value.dismissible)
        request.submit("route") { _, _ -> fail("uncertain write must not be repeated") }
    }

    @Test fun independentDialogsAllowSameNameWithoutSharingResults() = runBlocking {
        val first = RouteSave(points)
        val second = RouteSave(points.reversed())
        first.submit("same") { _, _ -> }
        assertEquals(RouteSaveStatus.EDITING, second.state.value)
        second.submit("same") { _, saved -> assertEquals(points.reversed(), saved) }
        assertEquals(RouteSaveStatus.SAVED, second.state.value)
    }
}
