package com.vincenthzr.locationspoofer.data.repository

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class StopSessionTest {
    @Test fun axesAreValidButMissingNonFiniteAndOutOfBoundsAreNot() {
        assertEquals(0.0 to 90.0, restoredCoordinates("0", "90"))
        assertEquals(-90.0 to 0.0, restoredCoordinates("-90", "0"))
        assertEquals(0.0 to 0.0, restoredCoordinates("0", "0"))
        for (bad in listOf("", "NaN", "Infinity", "181")) {
            assertNull(restoredCoordinates(bad, "0"))
            assertNull(restoredCoordinates("0", bad))
        }
    }

    @Test fun failedPublishAndPermissionDoNotLockLocalStop() = runBlocking {
        assertEquals(StopReport(false, false), stopSession({ error("offline") }, {}, {}, { false }))
    }

    @Test fun successRunsEachStepOnce() = runBlocking {
        val calls = mutableListOf<String>()
        stopSession({ calls.add("publish") }, { calls.add("providers") },
            { calls.add("service") }, { calls.add("permission") })
        assertEquals(listOf("publish", "providers", "service", "permission"), calls)
    }

    @Test fun rejectedConfigStillStopsService() = runBlocking {
        var released = false
        val report = stopSession({ false }, {}, {}, { released = true; true })
        assertTrue(released)
        assertFalse(report.configPublished)
        assertTrue(report.cleanupComplete)
    }

    @Test fun serviceFailureIsNotAPublicationFailure() = runBlocking {
        var released = false
        val error = runCatching {
            stopSession({ true }, {}, { throw SecurityException() }, { released = true; true })
        }.exceptionOrNull() as StopIncompleteException
        assertTrue(error.configPublished)
        assertFalse(error.serviceStopped)
        assertTrue(released)
    }

    @Test fun independentFailuresAreNotMasked() = runBlocking {
        val error = runCatching {
            stopSession({ error("publish") }, { error("providers") },
                { error("service") }, { error("permission") })
        }.exceptionOrNull() as StopIncompleteException
        assertFalse(error.configPublished)
        assertFalse(error.serviceStopped)
        assertEquals(listOf("publish", "providers", "service", "permission"), error.suppressed.map { it.message })
    }

    @Test fun providerExceptionDoesNotSkipLaterSteps() = runBlocking {
        var released = false
        val report = stopSession({ true }, { error("providers") }, {}, { released = true; true })
        assertTrue(report.configPublished && released)
        assertFalse(report.cleanupComplete)
    }

    @Test fun cancellationDuringPublicationStillAttemptsBoundedStop() = runBlocking {
        var stopped = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            stopSession({ awaitCancellation() }, {}, {
                currentCoroutineContext().ensureActive()
                stopped = true
            }, { true })
        }
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(stopped)
    }

    @Test fun internalCancellationRemainsCancellation() = runBlocking {
        val cause = CancellationException("synthetic")
        val failure = runCatching {
            stopSession({ throw cause }, {}, { error("service") }, { true })
        }.exceptionOrNull()
        assertSame(cause, failure)
    }
}
