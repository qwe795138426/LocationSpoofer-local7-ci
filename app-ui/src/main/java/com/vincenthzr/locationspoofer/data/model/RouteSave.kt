package com.vincenthzr.locationspoofer.data.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RouteSaveStatus { EDITING, SAVING, FAILED, UNCERTAIN, SAVED }

internal val RouteSaveStatus.editable: Boolean
    get() = this == RouteSaveStatus.EDITING || this == RouteSaveStatus.FAILED

internal val RouteSaveStatus.dismissible: Boolean
    get() = editable || this == RouteSaveStatus.UNCERTAIN

/** One bookmark dialog owns one draft. A late result cannot dismiss a different dialog. */
internal class RouteSave(points: List<RoutePoint>) {
    val points = points.toList()
    private val status = MutableStateFlow(RouteSaveStatus.EDITING)
    val state = status.asStateFlow()

    suspend fun submit(name: String, insert: suspend (String, List<RoutePoint>) -> Unit) {
        val before = status.value
        if (name.isBlank() || (before != RouteSaveStatus.EDITING && before != RouteSaveStatus.FAILED)) return
        if (!status.compareAndSet(before, RouteSaveStatus.SAVING)) return
        var insertionStarted = false
        try {
            currentCoroutineContext().ensureActive()
            insertionStarted = true
            insert(name, points)
            // A normally returned insert has committed; a later cancellation
            // must not reopen the draft and allow the same route to be inserted twice.
            status.value = RouteSaveStatus.SAVED
        } catch (e: CancellationException) {
            // Once the callback starts, a cancelled handoff cannot establish
            // whether storage committed; require the user to check the list.
            status.value = if (insertionStarted) RouteSaveStatus.UNCERTAIN else before
            throw e
        } catch (_: Exception) {
            status.value = RouteSaveStatus.FAILED
        }
    }
}
