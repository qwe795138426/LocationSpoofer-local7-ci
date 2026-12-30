package com.vincenthzr.locationspoofer.data.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class RouteSaveStatus { EDITING, SAVING, FAILED, UNCERTAIN, SAVED }

internal val RouteSaveStatus.editable: Boolean
    get() = this == RouteSaveStatus.EDITING || this == RouteSaveStatus.FAILED

internal val RouteSaveStatus.dismissible: Boolean
    get() = editable || this == RouteSaveStatus.UNCERTAIN

/** Retained by the view model so recreating a dialog does not start a second request. */
internal data class RouteSaveDraft(
    val request: RouteSave,
    val name: String,
    val checkingName: String? = null
)

internal class RouteSaveSession {
    private val draft = MutableStateFlow<RouteSaveDraft?>(null)
    val state = draft.asStateFlow()

    fun open(points: List<RoutePoint>) {
        draft.compareAndSet(null, RouteSaveDraft(RouteSave(points), ""))
    }

    fun updateName(request: RouteSave, name: String) {
        draft.update { current ->
            if (current?.request === request && current.checkingName == null && request.state.value.editable) {
                current.copy(name = name)
            } else current
        }
    }

    fun checkSaved(request: RouteSave) {
        val status = request.state.value
        if (status != RouteSaveStatus.FAILED && status != RouteSaveStatus.UNCERTAIN) return
        val attempted = request.attemptedName ?: return
        draft.update { if (it?.request === request) it.copy(checkingName = attempted) else it }
    }

    fun returnToDraft(request: RouteSave) {
        draft.update { if (it?.request === request) it.copy(checkingName = null) else it }
    }

    // UI events run on Main. Read the latest field even if Compose has not rendered it yet.
    suspend fun submit(
        request: RouteSave,
        displayedStatus: RouteSaveStatus,
        insert: suspend (String, List<RoutePoint>) -> Unit
    ) {
        val current = draft.value ?: return
        if (current.request !== request || current.checkingName != null || request.state.value != displayedStatus) return
        request.submit(current.name, insert)
    }

    fun close(request: RouteSave): Boolean {
        while (true) {
            val current = draft.value ?: return false
            val status = request.state.value
            if (current.request !== request || current.checkingName != null) return false
            if (!status.dismissible && status != RouteSaveStatus.SAVED) return false
            if (draft.compareAndSet(current, null)) return true
        }
    }
}

/** One bookmark dialog owns one draft. A late result cannot dismiss a different dialog. */
internal class RouteSave(points: List<RoutePoint>) {
    val points = points.toList()
    // A failed draft can be renamed before the user checks the library.
    var attemptedName: String? = null
        private set
    private val status = MutableStateFlow(RouteSaveStatus.EDITING)
    val state = status.asStateFlow()

    suspend fun submit(name: String, insert: suspend (String, List<RoutePoint>) -> Unit) {
        val before = status.value
        if (name.isBlank() || (before != RouteSaveStatus.EDITING && before != RouteSaveStatus.FAILED)) return
        if (!status.compareAndSet(before, RouteSaveStatus.SAVING)) return
        var insertionStarted = false
        try {
            currentCoroutineContext().ensureActive()
            attemptedName = name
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
