package com.vincenthzr.locationspoofer.data.model

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RouteEditTest {
    private val a = RoutePoint(0.0, 0.0, 3.0)
    private val b = RoutePoint(1.0, 1.0, 7.0)
    private val c = RoutePoint(2.0, 2.0, 11.0)
    private val saved = SavedRoute("original", listOf(a, b, c), 17)
    private val initial = AppState(isInitializing = false, savedRoutes = listOf(saved))
    private val editing = RouteLoad(initial, RouteSource.Saved(saved)).loaded(initial).editWaypoints()

    @Test fun loadedBookmarkAndPendingSaveRemainIndependent() = runBlocking {
        val pending = RouteSave(editing.routePoints)
        val reversed = editing.reverseWaypoints(editing.routePoints)
        assertEquals(listOf(c, b, a), reversed.routePoints)
        assertEquals(RoutePlanStage.SELECTING, reversed.routePlanStage)
        assertEquals(listOf(a, b, c), reversed.savedRoutes.single().points)
        assertSame(saved, reversed.savedRoutes.single())
        assertEquals(listOf(a, b, c), pending.points)
        RouteSave(reversed.routePoints).submit("return") { _, points -> assertEquals(listOf(c, b, a), points) }
        assertEquals(editing, reversed.reverseWaypoints(reversed.routePoints))
    }

    @Test fun closedLoopKeepsDuplicatesAndWaitsAttachedToTheirVisits() {
        val end = a.copy(waitSec = 19.0)
        val loop = listOf(a, b, b, c, end)
        val draft = editing.copy(routePoints = loop, routePlanStage = RoutePlanStage.IDLE)
        assertEquals(listOf(end, c, b, b, a), draft.reverseWaypoints(loop).routePoints)
    }

    @Test fun fixedPreviewDoesNotMoveOrUnpinTheActivePoint() {
        val fixed = editing.copy(isSpoofingActive = true, latitudeInput = "4", longitudeInput = "5",
            pinnedCollectedLocationId = 11, pinnedLocationName = "fixed", selectedCollectionRouteId = 17)
        assertEquals(fixed.copy(routePoints = listOf(c, b, a), selectedCollectionRouteId = null),
            fixed.reverseWaypoints(fixed.routePoints))
    }

    @Test fun obsoleteActionsCannotChangeTheReversedDraft() {
        val old = editing.routePoints
        val load = RouteLoad(editing, RouteSource.Saved(saved))
        val reversed = editing.reverseWaypoints(old)
        assertSame(reversed, reversed.reverseWaypoints(old))
        assertSame(reversed, reversed.clearWaypoints(old))
        assertEquals(LoadDecision.STALE, load.decision(reversed, null, true))
    }

    @Test fun onlyEditableDraftsWithTwoOrMorePointsCanReverse() {
        val pair = editing.copy(routePoints = listOf(a, b))
        assertEquals(listOf(b, a), pair.reverseWaypoints(pair.routePoints).routePoints)
        for (blocked in listOf(editing.copy(routePoints = emptyList()), editing.copy(routePoints = listOf(a)),
            editing.copy(roadPlan = RoadPlan(editing.routePoints)), editing.copy(fixedAction = FixedAction.STARTING),
            editing.copy(fixedAction = FixedAction.STOPPING), editing.copy(fixedAction = FixedAction.UNCONFIRMED),
            editing.copy(routePlanStage = RoutePlanStage.READY), editing.copy(routePlanStage = RoutePlanStage.STARTING),
            editing.copy(routePlanStage = RoutePlanStage.RUNNING))) {
            assertFalse(blocked.canReverseWaypoints)
            assertSame(blocked, blocked.reverseWaypoints(blocked.routePoints))
        }
    }
}
