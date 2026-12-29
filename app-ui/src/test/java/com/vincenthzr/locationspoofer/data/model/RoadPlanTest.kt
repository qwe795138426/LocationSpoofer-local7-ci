package com.vincenthzr.locationspoofer.data.model

import org.junit.Assert.*
import org.junit.Test

class RoadPlanTest {
    private val points = listOf(RoutePoint(1.0, 2.0), RoutePoint(3.0, 4.0))
    private val failed = RoadPlan(points, RoadPlanFailure.INCOMPLETE)
    private val ready = AppState(
        routePlanStage = RoutePlanStage.READY, routePoints = points, useRealRoute = true,
        selectedCollectionRouteId = 7L, roadPlan = failed
    )

    @Test fun editReadyRouteKeepsTheDraftAndItsOptions() {
        val draft = ready.copy(roadPlan = null)
        val edited = draft.editWaypoints()
        assertEquals(draft.copy(routePlanStage = RoutePlanStage.SELECTING, selectedCollectionRouteId = null), edited)
        assertSame(points, edited.routePoints)
    }

    @Test fun clearOnlyAffectsTheConfirmedDraft() {
        val draft = ready.copy(roadPlan = null).editWaypoints()
        val replaced = draft.copy(routePoints = points.toList())
        assertSame(replaced, replaced.clearWaypoints(points))
        val changed = draft.copy(routePoints = points.reversed())
        assertSame(changed, changed.clearWaypoints(points))
        assertTrue(draft.clearWaypoints(points).routePoints.isEmpty())
        assertEquals(2, points.size)
    }

    @Test fun runningAndPendingRoutesCannotBeEditedOrCleared() {
        val running = ready.copy(routePlanStage = RoutePlanStage.RUNNING, roadPlan = null)
        for (state in listOf(running, ready, ready.copy(roadPlan = RoadPlan(points)))) {
            assertSame(state, state.editWaypoints())
            assertSame(state, state.clearWaypoints(points))
        }
    }

    @Test fun speedLabelUsesCustomValueAndKeepsFractionalPresets() {
        val custom = ready.copy(routeSimMode = SimMode.CUSTOM, customSpeedMs = 2.7)
        assertEquals(2.7, custom.routeDisplaySpeedMs, 0.0001)
        assertEquals(1.4, custom.copy(routeSimMode = SimMode.WALKING).routeDisplaySpeedMs, 0.0001)
        assertEquals(5.5, custom.copy(routeSimMode = SimMode.CYCLING).routeDisplaySpeedMs, 0.0001)
    }

    @Test fun cancelRetainsOriginalWaypointsAndSettings() {
        val pending = RoadPlan(points)
        for (plan in listOf(pending, failed)) {
            val cancelled = ready.copy(roadPlan = plan).resolveRoadPlan(plan, RoadPlanChoice.CANCEL)
            assertEquals(ready.copy(roadPlan = null), cancelled)
            assertFalse(cancelled.acceptsRoadPlan(plan))
        }
    }

    @Test fun editKeepsPointsWithoutBindingToOriginalCollection() {
        val result = ready.resolveRoadPlan(failed, RoadPlanChoice.EDIT)
        assertEquals(RoutePlanStage.SELECTING, result.routePlanStage)
        assertEquals(points, result.routePoints)
        assertNull(result.selectedCollectionRouteId)
        assertNull(result.roadPlan)
    }

    @Test fun deferredResultNeedsExplicitStartAndRejectsStaleOrFallbackChoice() {
        val pending = RoadPlan(points)
        val searching = ready.copy(roadPlan = pending)
        assertFalse(searching.canStartFixed)
        val deferred = searching.deferRoadStart()
        assertTrue(deferred.roadStartDeferred)
        assertSame(pending, deferred.roadPlan)
        assertTrue(deferred.canStartFixed)
        assertFalse(deferred.canBeginRoute)
        val complete = RoadPlan(points, result = points.reversed())
        val state = ready.copy(roadPlan = complete)
        assertFalse(state.canBeginRoute)
        assertSame(state, state.resolveRoadPlan(pending, RoadPlanChoice.START))
        assertSame(state, state.resolveRoadPlan(complete, RoadPlanChoice.STRAIGHT))
        assertTrue(state.resolveRoadPlan(complete, RoadPlanChoice.START).canBeginRoute)
    }

    @Test fun activeFixedKeepsEditorButNotStart() {
        val fixed = ready.copy(roadPlan = null, isSpoofingActive = true)
        assertFalse(fixed.canBeginRoute)
        assertEquals(RoutePlanStage.SELECTING, fixed.editWaypoints().routePlanStage)
        assertSame(points, fixed.sessionStopped().routePoints)
    }

    @Test fun explicitStraightChoiceConsumesPlanOnce() {
        val result = ready.resolveRoadPlan(failed, RoadPlanChoice.STRAIGHT)
        assertEquals(ready.copy(roadPlan = null, useRealRoute = false), result)
        assertSame(result, result.resolveRoadPlan(failed, RoadPlanChoice.RETRY))
    }

    @Test fun oldDialogAndOldResultCannotConsumeRetryWithSamePoints() {
        val retry = ready.resolveRoadPlan(failed, RoadPlanChoice.RETRY)
        assertTrue(retry.useRealRoute)
        assertNull(retry.roadPlan)
        val newer = retry.copy(roadPlan = RoadPlan(points))
        assertFalse(newer.acceptsRoadPlan(failed))
        assertSame(newer, newer.resolveRoadPlan(failed, RoadPlanChoice.STRAIGHT))
        assertSame(newer, newer.resolveRoadPlan(failed, RoadPlanChoice.CANCEL))
    }

    @Test fun pendingCannotChooseFallback() {
        val pending = RoadPlan(points)
        val state = ready.copy(roadPlan = pending)
        assertTrue(state.acceptsRoadPlan(pending))
        assertSame(state, state.resolveRoadPlan(pending, RoadPlanChoice.STRAIGHT))
    }

    @Test fun changedRouteCannotApplyStaleDecision() {
        for (state in listOf(ready.copy(routePoints = points.reversed()), ready.copy(useRealRoute = false),
            ready.copy(routePlanStage = RoutePlanStage.IDLE))) {
            assertFalse(state.acceptsRoadPlan(failed))
            assertEquals(state.copy(roadPlan = null), state.resolveRoadPlan(failed, RoadPlanChoice.EDIT))
        }
    }
}
