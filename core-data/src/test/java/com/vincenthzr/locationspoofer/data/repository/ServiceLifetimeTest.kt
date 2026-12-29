package com.vincenthzr.locationspoofer.data.repository

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ServiceLifetimeTest {
    private val service = ServiceLifetime()

    @Test fun snapshotsIgnoreOldDestroyedCallbacks() {
        assertEquals(ServiceSnapshot(0, false), service.snapshots.value)
        val old = service.created()
        val replacement = service.created()
        service.destroyed(old)
        assertEquals(ServiceSnapshot(replacement, true), service.snapshots.value)
        service.destroyed(replacement)
        assertEquals(ServiceSnapshot(replacement, false), service.snapshots.value)
    }

    @Test fun absentIsIdempotent() = runBlocking {
        repeat(2) { service.stop { false } }
    }

    @Test fun rejectionIsNotSuccess() = runBlocking {
        val failure = runCatching { service.stop { throw SecurityException() } }.exceptionOrNull()
        assertTrue(failure is SecurityException)
    }

    @Test fun requestWithoutObservedInstanceIsUncertain() = runBlocking {
        assertTrue(runCatching { service.stop { true } }.isFailure)
    }

    @Test fun acceptedWaitsForDestruction() = runBlocking {
        val id = service.created()
        val stopping = async(start = CoroutineStart.UNDISPATCHED) { service.stop { true } }
        assertFalse(stopping.isCompleted)
        service.destroyed(id)
        stopping.await()
    }

    @Test fun timeoutPermitsRetryEvenWhenSystemReportsAbsent() = runBlocking {
        val id = service.created()
        for (accepted in listOf(true, false)) {
            val failure = runCatching { service.stop(20) { accepted } }.exceptionOrNull()
            assertTrue(failure is IllegalStateException && failure !is CancellationException)
        }
        service.stop { service.destroyed(id); true }
    }

    @Test fun oldCallbackCannotConfirmReplacement() = runBlocking {
        val old = service.created()
        val newer = service.created()
        val stopping = async(start = CoroutineStart.UNDISPATCHED) { service.stop { true } }
        service.destroyed(old)
        assertFalse(stopping.isCompleted)
        service.destroyed(newer)
        stopping.await()
    }

    @Test fun replacementDuringStopIsNotSuccess() = runBlocking {
        val old = service.created()
        val result = runCatching { service.stop { service.created(); service.destroyed(old); true } }
        assertTrue(result.isFailure)
    }

    @Test fun callerCancellationPropagates() = runBlocking {
        service.created()
        val stopping = launch(start = CoroutineStart.UNDISPATCHED) { service.stop { true } }
        stopping.cancelAndJoin()
        assertTrue(stopping.isCancelled)
    }
}
