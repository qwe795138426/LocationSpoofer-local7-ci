package com.vincenthzr.locationspoofer.data.model

import kotlinx.coroutines.runBlocking

private suspend fun checkSaveHistory() {
    val middle = RoutePoint(0.0, 0.01, 2.5)
    val points = listOf(RoutePoint(0.0, 0.0), middle, RoutePoint(0.0, 0.02))
    val session = RouteSaveSession()
    session.open(points)
    val request = requireNotNull(session.state.value).request
    val name = "#123" // literal attempted name, not a library search expression
    session.updateName(request, name)
    val history = SavedRoute(name, points, 1)
    var writes = 0
    var committed: SavedRoute? = null
    session.submit(request, RouteSaveStatus.EDITING) { title, submitted ->
        writes++
        committed = SavedRoute(title, SavedRouteJson.decode(SavedRouteJson.encode(submitted)), 2)
        error("failure after insert")
    }
    session.checkSaved(request)
    val checking = requireNotNull(session.state.value)
    val attempted = requireNotNull(checking.checkingName)
    val other = history.copy(id = 123, name = "other")
    val duplicate = requireNotNull(committed)
    val moved = history.copy(id = 3, points = points.toMutableList().apply { set(1, middle.copy(lng = 0.011)) })
    val waited = history.copy(id = 4, points = points.toMutableList().apply { set(1, middle.copy(waitSec = 2.51)) })
    fun compare(row: SavedRoute) = compareSavedPoints(request.points, row.points)
    check(listOf(other).forSaveCheck(attempted).isEmpty())
    check(compare(history) == RouteComparison.Same && compare(duplicate) == RouteComparison.Same)
    val refreshed = listOf(duplicate, moved, other, waited, history)
    check(refreshed.forSaveCheck(attempted).map { it.id } == listOf(2L, 3L, 4L, 1L))
    check(refreshed.reversed().forSaveCheck(attempted).map { it.id } == listOf(1L, 4L, 3L, 2L))
    check(compare(moved) == RouteComparison.Different(1, null))
    check(compare(waited) == RouteComparison.Different(null, 1))
    check(compare(waited.copy(points = waited.points.reversed())) == RouteComparison.Different(0, 1))
    check(compare(history.copy(points = points.dropLast(1))) == RouteComparison.DifferentCount)
    check(compare(history.copy(points = emptyList())) == RouteComparison.Unreadable)
    check(compare(history.copy(points = points.dropLast(1) + middle.copy(waitSec = Double.NaN))) == RouteComparison.Unreadable)
    check(emptyList<SavedRoute>().forSaveCheck(attempted).isEmpty())
    check(session.state.value === checking && request.state.value == RouteSaveStatus.FAILED)
    session.returnToDraft(request)
    check(writes == 1 && session.state.value == checking.copy(checkingName = null))
    check(request.state.value == RouteSaveStatus.FAILED && request.points == points)
}

private fun checkWaitRecovery() {
    val points = List(12) { i -> RoutePoint(0.0, i / 1000.0, if (i == 1) 15.0 else i.toDouble()) }
    val state = AppState(routePoints = points)
    val draft = RouteWaitDraft(points)
    draft.updateNumber("2")
    draft.updateValue("12.5", 1)
    for (invalid in listOf("", "0", "99", "x")) {
        draft.updateNumber(invalid)
        draft.updateValue("stale", 1)
        check(draft.index == null && draft.value.value.isEmpty())
        draft.confirm(1, 12.5) { _, _ -> error("invalid target applied") }
        draft.updateNumber("02")
        check(draft.index == 1 && draft.value.value == "12.5")
    }
    // Changing the target must not carry over the old value or a late text callback.
    draft.updateNumber("12")
    draft.updateValue("late", 1)
    check(draft.value.value == "11")
    draft.updateValue("2,50", 11)
    draft.updateNumber("")
    val owner = kotlinx.coroutines.flow.MutableStateFlow<RouteWaitDraft?>(draft)
    val restored = requireNotNull(owner.value)
    restored.updateNumber("1")
    check(restored.value.value == "0")
    restored.updateNumber("12")
    check(restored.value.value == "2,50")
    restored.updateNumber("2")
    check(restored.value.value == "15") // editing point 12 replaced the single pending input
    restored.confirm(11, 2.5) { _, _ -> error("previous target applied") }
    for (invalid in listOf("", "2..5")) {
        restored.updateValue(invalid, 1)
        restored.updateNumber("")
        restored.updateNumber("2")
        check(restored.value.value == invalid)
        restored.confirm(1, 15.0) { _, _ -> error("stored value silently applied") }
    }
    restored.updateValue("12.5", 1)
    restored.updateNumber("")
    check(owner.compareAndSet(restored, null)) // cancel during an incomplete number
    val reopened = RouteWaitDraft(points)
    owner.value = reopened
    reopened.updateNumber("2")
    check(reopened.value.value == "15" && !owner.compareAndSet(restored, null))
    reopened.updateValue("12.5", 1)
    reopened.updateNumber("")
    reopened.updateNumber("2")
    val reversed = state.reverseWaypoints(points)
    check(reversed.routePoints == points.reversed())
    var applied = state
    reopened.confirm(1, 12.5) { index, seconds ->
        check(reversed.editWait(reopened.points, index, seconds) === reversed)
        applied = state.editWait(reopened.points, index, seconds)
    }
    check(applied.routePoints == points.toMutableList().apply { set(1, points[1].copy(waitSec = 12.5)) })
    check(points[1].waitSec == 15.0)
}

/** Actual route timing and wait edits, with synthetic coordinates and fake AppState. */
fun main() = runBlocking {
    checkSaveHistory()
    checkWaitRecovery()
    val points = listOf(RoutePoint(0.0, 0.0, 2.5), RoutePoint(0.0, 0.001, 15.0))
    val timing = requireNotNull(measureDraft(points))
    check(timing.meters > 100.0 && timing.meters < 120.0 && timing.waitSeconds == 17.5)
    check(timing.totalSeconds(2.5) == timing.meters / 2.5 + 17.5)
    for (speed in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
        check(timing.totalSeconds(speed) == null)
    }
    for (text in listOf("2.5", " 2,5 ", "٢٫٥")) check(parseWaitSeconds(text) == 2.5)
    for (text in listOf("", "-1", "NaN", "Infinity", "1:20", "1.2.3", "1e8")) {
        check(parseWaitSeconds(text) == null)
    }
    for (bad in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
        check(measureDraft(listOf(points.first().copy(waitSec = bad))) == null)
    }
    check(measureDraft(listOf(RoutePoint(Double.NaN, 0.0))) == null)
    check(measureDraft(listOf(RoutePoint(91.0, 0.0))) == null)
    check(measureDraft(emptyList()) == null)
    val state = AppState(routePoints = points)
    val waitDraft = RouteWaitDraft(points)
    check(waitDraft.points === points && waitDraft.number.value == "2" && waitDraft.value.value == "15")
    waitDraft.updateValue("12.5")
    val reattached = waitDraft // A recreated UI reads the retained owner again.
    check(reattached.number.value == "2" && reattached.value.value == "12.5")
    reattached.updateNumber("02")
    check(reattached.index == 1 && reattached.value.value == "12.5")
    reattached.updateNumber("1")
    check(reattached.index == 0 && reattached.value.value == "2.5")
    reattached.updateNumber("99")
    reattached.updateValue("must not apply")
    check(reattached.index == null && reattached.value.value.isEmpty())
    reattached.updateNumber("1")
    check(reattached.value.value == "2.5")
    check(state.routePoints === points && points[0].waitSec == 2.5) // no write before confirm
    reattached.updateValue("1.2.3")
    reattached.confirm(0, 2.5) { _, _ -> error("invalidated input applied") }
    reattached.updateNumber("2")
    reattached.updateValue("2,5")
    reattached.confirm(0, 2.5) { _, _ -> error("previous point applied") }
    var edited = state
    reattached.confirm(1, 2.5) { index, seconds -> edited = state.editWait(points, index, seconds) }
    check(edited.routePoints == listOf(points.first(), points.last().copy(waitSec = 2.5)))
    val replacementPoints = points.toList()
    val holder = kotlinx.coroutines.flow.MutableStateFlow<RouteWaitDraft?>(waitDraft)
    holder.value = RouteWaitDraft(replacementPoints)
    check(!holder.compareAndSet(waitDraft, null)) // late dismiss cannot close a newer editor
    val replacementState = state.copy(routePoints = replacementPoints)
    check(replacementState.editWait(waitDraft.points, 0, 12.5) === replacementState)
    val changed = state.editWait(points, 1, 4.75)
    check(changed.routePoints[1].waitSec == 4.75 && state.routePoints[1].waitSec == 15.0)
    check(state.editWait(points.toList(), 1, 4.75) === state)
    check(state.editWait(points, 1, Double.NaN) === state)
    check(state.copy(routeInProgress = true).let { it.editWait(points, 1, 5.0) === it })
    check(state.copy(roadPlan = Any()).let { it.editWait(points, 1, 5.0) === it })

    val saved = SavedRoute("synthetic route", points, 7)
    val draft = listOf(RoutePoint(10.0, 20.0))
    val context = AppState(routePoints = draft, savedRoutes = listOf(saved), useRealRoute = true)
    // Edit -> save -> synthetic storage round trip -> list refresh -> replace draft.
    val session = RouteSaveSession()
    session.open(edited.routePoints)
    val save = requireNotNull(session.state.value).request
    session.updateName(save, saved.name)
    var library = context
    session.submit(save, RouteSaveStatus.EDITING) { title, submitted ->
        val row = SavedRoute(title, SavedRouteJson.decode(SavedRouteJson.encode(submitted)), 8)
        library = context.copy(savedRoutes = listOf(row, saved))
    }
    check(save.state.value == RouteSaveStatus.SAVED && session.close(save))
    val selected = RouteSource.Saved(library.savedRoutes.first())
    val replace = RouteLoad(library, selected)
    check(replace.decision(library, null, false) == LoadDecision.CONFIRM)
    check(library.routePoints === draft) // no replacement on cancel
    val reordered = library.copy(savedRoutes = library.savedRoutes.reversed())
    check(selected.isCurrent(reordered) && !selected.isCurrent(context))
    val changedRow = selected.route.copy(points = points)
    val refreshed = library.copy(savedRoutes = listOf(saved, changedRow))
    check(!selected.isCurrent(refreshed) && replace.decision(refreshed, null, true) == LoadDecision.STALE)
    check(replace.decision(reordered, null, true) == LoadDecision.LOAD)
    check(replace.loaded(reordered).routePoints == edited.routePoints)

    val request = RouteLoad(context, RouteSource.Saved(saved))
    check(request.decision(context, null, false) == LoadDecision.CONFIRM)
    check(request.decision(context, null, true) == LoadDecision.LOAD)
    check(request.decision(context.copy(routeInProgress = true), null, true) == LoadDecision.BUSY)
    check(request.decision(context.copy(routePoints = draft.toList()), null, true) == LoadDecision.STALE)
    check(request.decision(context.copy(savedRoutes = emptyList()), null, true) == LoadDecision.STALE)
    val loaded = request.loaded(context)
    check(loaded.routePoints == points && loaded.routePlanStage == RoutePlanStage.READY)
    check(loaded.useRealRoute && loaded.latitudeInput == context.latitudeInput && loaded.pinnedCollectedLocationId == context.pinnedCollectedLocationId)
    for (bad in listOf(listOf(RoutePoint(Double.NaN, 0.0)), listOf(RoutePoint(0.0, 181.0)), listOf(RoutePoint(0.0, 0.0, -1.0)))) {
        val invalid = SavedRoute("damaged", bad, 8)
        val current = context.copy(savedRoutes = listOf(invalid))
        check(RouteLoad(current, RouteSource.Saved(invalid)).decision(current, null, true) == LoadDecision.INVALID)
        check(current.routePoints === draft)
    }
    println("PASS: synthetic route timing, input validation, save/load confirmation, stale and busy guards")
}
