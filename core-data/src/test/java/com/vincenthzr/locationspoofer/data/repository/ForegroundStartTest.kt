package com.vincenthzr.locationspoofer.data.repository

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ForegroundStartTest {
    private val starts = ForegroundStart()

    @Test fun publicationRejectedNeverDispatches() = runBlocking {
        var dispatched = false
        for (crash in listOf(false, true)) {
            val error = runCatching {
                confirmStart({ if (crash) error("offline") else false }, {}, { dispatched = true })
            }.exceptionOrNull() as StartNotConfirmed
            assertFalse(error.published)
            assertTrue(error.cleanupConfirmed)
            assertFalse(dispatched)
        }
    }

    @Test fun refusalAndTimeoutAreNotSuccess() = runBlocking {
        for (case in 0..2) {
            val failure = runCatching {
                confirmStart({ true }, {}) {
                    starts.await(50) { id ->
                        when (case) {
                            0 -> throw SecurityException()
                            1 -> starts.promote(id) { throw SecurityException() }
                            else -> Unit
                        }
                    }
                }
            }.exceptionOrNull() as StartNotConfirmed
            assertTrue(failure.published)
        }
    }

    @Test fun failedCleanupRetainsBothFailures() = runBlocking {
        val failure = runCatching {
            confirmStart({ true }, { error("cleanup") }) { throw SecurityException() }
        }.exceptionOrNull() as StartNotConfirmed
        assertTrue(failure.published)
        assertFalse(failure.cleanupConfirmed)
        assertTrue(failure.cause is SecurityException)
        assertEquals("cleanup", failure.suppressed.single().message)
    }

    @Test fun successDoesNotRunCleanup() = runBlocking {
        val calls = mutableListOf<String>()
        confirmStart({ calls.add("publish") }, { fail() }) { calls.add("foreground") }
        assertEquals(listOf("publish", "foreground"), calls)
    }

    @Test fun requiresMatchingPromotionExactlyOnce() = runBlocking {
        var token = ""
        val pending = async(start = CoroutineStart.UNDISPATCHED) { starts.await { token = it } }
        assertFalse(pending.isCompleted)
        assertFalse(starts.promote("old") { fail() })
        assertFalse(starts.promote(null) { fail() })
        assertTrue(starts.promote(token) {})
        assertFalse(starts.promote(token) { fail() })
        pending.await()
    }

    @Test fun cancellationInvalidatesTokenBeforeRetry() = runBlocking {
        var token = ""
        val first = launch(start = CoroutineStart.UNDISPATCHED) { starts.await { token = it } }
        first.cancelAndJoin()
        assertTrue(first.isCancelled)
        starts.await { id ->
            assertFalse(starts.promote(token) { fail() })
            assertTrue(starts.promote(id) {})
        }
    }

    @Test fun duplicateRequestCannotStealOriginal() = runBlocking {
        var token = ""
        val first = async(start = CoroutineStart.UNDISPATCHED) { starts.await { token = it } }
        assertTrue(runCatching { starts.await { fail() } }.isFailure)
        assertTrue(starts.promote(token) {})
        first.await()
    }

    @Test fun stopInvalidatesOutstandingRequest() = runBlocking {
        var token = ""
        val first = async(start = CoroutineStart.UNDISPATCHED) { runCatching { starts.await { token = it } } }
        starts.invalidate()
        assertFalse(starts.promote(token) { fail() })
        assertTrue(first.await().isFailure)
    }
}
