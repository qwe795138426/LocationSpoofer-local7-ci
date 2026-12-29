package com.vincenthzr.locationspoofer.data.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** Acknowledges only this process's foreground promotion, not delivery to a location client. */
class ForegroundStart {
    private class Request(val id: String = UUID.randomUUID().toString()) {
        val result = CompletableDeferred<Boolean>()
    }
    private var pending: Request? = null

    suspend fun await(timeoutMs: Long = 7_500, dispatch: (String) -> Unit) {
        val request = Request()
        synchronized(this) {
            check(pending == null) { "Foreground start already pending" }
            pending = request
        }
        try {
            dispatch(request.id)
            check(withTimeoutOrNull(timeoutMs) { request.result.await() } == true) {
                "Foreground promotion not confirmed"
            }
        } finally {
            synchronized(this) { if (pending === request) pending = null }
        }
    }

    /** Run only a matching, still-awaited request. The service and stop dispatcher use the main thread. */
    @Synchronized
    fun promote(id: String?, action: () -> Unit): Boolean {
        val request = pending ?: return false
        if (request.id != id || request.result.isCompleted) return false
        return try {
            action()
            request.result.complete(true)
            true
        } catch (e: CancellationException) {
            request.result.cancel(e)
            throw e
        } catch (_: Exception) {
            request.result.complete(false)
            false
        }
    }

    @Synchronized
    fun invalidate() {
        pending?.result?.complete(false)
    }
}

class StartNotConfirmed(val published: Boolean, cause: Exception? = null) :
    IllegalStateException("Session start unconfirmed: published=$published", cause) {
    var cleanupConfirmed: Boolean = false
        internal set
}

internal suspend fun confirmStart(
    publish: suspend () -> Boolean,
    cleanup: suspend () -> Unit,
    foreground: suspend () -> Unit
) {
    var published = false
    try {
        published = publish()
        check(published) { "Start publication rejected" }
        foreground()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val failure = StartNotConfirmed(published, e)
        // A failed publication may still have queued the desired state. Supersede it with stop.
        try {
            cleanup()
            failure.cleanupConfirmed = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cleanupError: Exception) {
            failure.addSuppressed(cleanupError)
        }
        throw failure
    }
}
