package com.vincenthzr.locationspoofer.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Only describes this stop request. Publication is not proof of a downstream location change. */
class StopIncompleteException internal constructor(
    val configPublished: Boolean,
    val serviceStopped: Boolean
) : IllegalStateException("Stop incomplete: configPublished=$configPublished, serviceStopped=$serviceStopped")

data class StopReport(val configPublished: Boolean, val cleanupComplete: Boolean)

internal fun restoredCoordinates(lat: String, lng: String): Pair<Double, Double>? {
    val latitude = lat.toDoubleOrNull() ?: return null
    val longitude = lng.toDoubleOrNull() ?: return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    return latitude to longitude
}

/** Only an unconfirmed local service stop prevents a new start. */
internal suspend fun stopSession(
    publishInactive: suspend () -> Boolean,
    clearProviders: () -> Unit,
    stopService: suspend () -> Unit,
    releasePermission: suspend () -> Boolean
): StopReport {
    var cancellation: CancellationException? = null
    val failures = mutableListOf<Exception>()
    suspend fun attempt(action: suspend () -> Unit): Boolean = try {
        action()
        true
    } catch (e: CancellationException) {
        if (cancellation == null) cancellation = e
        false
    } catch (e: Exception) {
        failures.add(e)
        false
    }

    var published = false
    attempt { published = publishInactive() }
    val providers = attempt { clearProviders() }
    // Only protect the bounded service teardown, never the potentially blocking permission call.
    val stopped = withContext(NonCancellable) { attempt(stopService) }
    var released = false
    attempt { released = releasePermission() }
    currentCoroutineContext().ensureActive()
    cancellation?.let { throw it }
    if (!stopped) {
        val error = StopIncompleteException(published, stopped)
        failures.forEach(error::addSuppressed)
        throw error
    }
    return StopReport(published, providers && released)
}
