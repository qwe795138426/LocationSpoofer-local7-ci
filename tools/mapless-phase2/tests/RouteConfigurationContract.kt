package com.vincenthzr.locationspoofer.data.model

import kotlinx.coroutines.runBlocking

/** Actual route timing and wait edits, with synthetic coordinates and fake AppState. */
fun main() = runBlocking {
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
