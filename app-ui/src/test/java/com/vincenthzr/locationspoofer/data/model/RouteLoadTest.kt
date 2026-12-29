package com.vincenthzr.locationspoofer.data.model

import com.vincenthzr.locationspoofer.data.db.CollectionRouteRecord
import org.junit.Assert.*
import org.junit.Test

class RouteLoadTest {
    private val draft = listOf(RoutePoint(0.0, 1.0))
    private val target = SavedRoute("B", listOf(RoutePoint(2.0, 2.0), RoutePoint(3.0, 3.0)), 9)
    private val saved = RouteSource.Saved(target)
    private val record = CollectionRouteRecord(id = 5, name = "B",
        pointsJson = """[{"lat":0,"lng":0},{"lat":90,"lng":-180}]""")
    private val collected = RouteSource.Collected(record)
    private val state = AppState(routePlanStage = RoutePlanStage.SELECTING, routePoints = draft,
        savedRoutes = listOf(target))

    @Test fun oneUnsavedPointAlsoRequiresReplacementConsent() {
        for (source in listOf(saved, collected)) {
            val request = RouteLoad(state, source)
            assertEquals(LoadDecision.CONFIRM, request.decision(state, record, false))
            assertSame(draft, state.routePoints)
            assertEquals(LoadDecision.LOAD, request.decision(state, record, true))
            val result = request.loaded(state)
            assertEquals(RoutePlanStage.READY, result.routePlanStage)
            assertEquals(source.points, result.routePoints)
            assertEquals(state.savedRoutes, result.savedRoutes)
            assertEquals(LoadDecision.STALE, request.decision(result, record, true))
        }
    }

    @Test fun emptyOrIdenticalDraftDoesNotPrompt() {
        for (points in listOf(emptyList(), target.points)) {
            val current = state.copy(routePoints = points)
            assertEquals(LoadDecision.LOAD, RouteLoad(current, saved).decision(current, null, false))
        }
    }

    @Test fun changedDraftOrStageInvalidatesConfirmation() {
        val request = RouteLoad(state, saved)
        for (newer in listOf(state.copy(routePoints = draft.toList()),
            state.copy(routePlanStage = RoutePlanStage.READY), state.copy(selectedCollectionRouteId = 3))) {
            assertEquals(LoadDecision.STALE, request.decision(newer, null, true))
        }
    }

    @Test fun removedEditedOrSameNameReplacementCannotBeLoaded() {
        for (routes in listOf(emptyList(), listOf(target.copy(id = 10)), listOf(target.copy(points = draft)))) {
            assertEquals(LoadDecision.STALE, RouteLoad(state, saved).decision(state.copy(savedRoutes = routes), null, true))
        }
        val request = RouteLoad(state, collected)
        assertEquals(LoadDecision.STALE, request.decision(state, null, true))
        assertEquals(LoadDecision.STALE, request.decision(state, record.copy(pointsJson = "[]"), true))
    }

    @Test fun planningStartingRunningAndStoppingCannotBeOverwritten() {
        for (current in listOf(state.copy(roadPlan = RoadPlan(draft)),
            state.copy(routePlanStage = RoutePlanStage.STARTING),
            state.copy(routePlanStage = RoutePlanStage.RUNNING),
            state.copy(fixedAction = FixedAction.STOPPING))) {
            for (source in listOf(saved, collected)) {
                assertEquals(LoadDecision.BUSY, RouteLoad(state, source).decision(current, record, true))
            }
        }
    }

    @Test fun invalidPointsCannotReplaceDraft() {
        for (points in listOf(emptyList(), listOf(RoutePoint(Double.NaN, 0.0)),
            listOf(RoutePoint(0.0, 181.0)), listOf(RoutePoint(91.0, 0.0)))) {
            val damaged = target.copy(points = points)
            val current = state.copy(savedRoutes = listOf(damaged))
            assertEquals(LoadDecision.INVALID, RouteLoad(current, RouteSource.Saved(damaged)).decision(current, null, true))
        }
    }

    @Test fun singlePointCanBeExtendedRatherThanStrandedInReady() {
        val one = target.copy(points = draft)
        val current = state.copy(savedRoutes = listOf(one))
        val request = RouteLoad(current, RouteSource.Saved(one))
        assertEquals(LoadDecision.LOAD, request.decision(current, null, false))
        assertEquals(RoutePlanStage.SELECTING, request.loaded(current).routePlanStage)
    }

    @Test fun previewPreservesActiveFixedPositionAndPin() {
        val fixed = state.copy(isSpoofingActive = true, latitudeInput = "5", longitudeInput = "6",
            pinnedCollectedLocationId = 42L, pinnedLocationName = "pin")
        val request = RouteLoad(fixed, collected)
        assertEquals(LoadDecision.LOAD, request.decision(fixed, record, true))
        val result = request.loaded(fixed)
        assertEquals(5L, result.selectedCollectionRouteId)
        assertEquals("5", result.latitudeInput)
        assertEquals("6", result.longitudeInput)
        assertEquals(42L, result.pinnedCollectedLocationId)
        assertEquals("pin", result.pinnedLocationName)
        assertFalse(result.canBeginRoute)
        assertNull(result.preferredEnvironmentRouteId)
        assertEquals(5L, result.sessionStopped().preferredEnvironmentRouteId)
    }
}
