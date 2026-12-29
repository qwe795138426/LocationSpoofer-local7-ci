package com.vincenthzr.locationspoofer.data.model

import org.junit.Assert.*
import org.junit.Test

class RouteStartTest {
    private val draft = listOf(RoutePoint(0.0, 1.0), RoutePoint(1.0, 2.0))
    private val road = listOf(draft.first(), RoutePoint(0.5, 1.5), draft.last())
    private val ready = AppState(isInitializing = false, routePlanStage = RoutePlanStage.READY, routePoints = draft)
    private val starting = ready.copy(routePlanStage = RoutePlanStage.STARTING)

    @Test fun mutuallyExclusiveStarts() {
        assertTrue(ready.canBeginRoute)
        for (busy in listOf(starting, ready.copy(roadPlan = RoadPlan(draft)),
            ready.copy(fixedAction = FixedAction.STARTING), ready.copy(isSpoofingActive = true))) {
            assertFalse(busy.canBeginRoute)
            assertFalse(busy.canStartFixed)
        }
        assertTrue(starting.canStopFixed)
        assertFalse(starting.isSpoofingActive)
    }

    @Test fun preparationFailureKeepsDraft() {
        assertEquals(ready, starting.routeStartFailed(false))
    }

    @Test fun unknownRequestKeepsStopUntilCleaned() {
        val unknown = starting.routeStartFailed(true)
        assertTrue(unknown.canStopFixed)
        assertFalse(unknown.isSpoofingActive)
        assertSame(unknown, unknown.confirmRoute(road))
        assertEquals(ready, unknown.sessionStopped())
    }

    @Test fun stopWinsAgainstLateResults() {
        val stopping = starting.copy(fixedAction = FixedAction.STOPPING)
        assertSame(stopping, stopping.confirmRoute(road))
        assertSame(stopping, stopping.routeStartFailed(true))
        val stopped = stopping.sessionStopped()
        assertEquals(ready, stopped)
        assertSame(stopped, stopped.confirmRoute(road))
    }

    @Test fun normalStopFirstSuccessClearsRoute() {
        val running = starting.confirmRoute(road)
        assertFalse(running.keepInterruptedRouteOnStop)
        val stopped = running.copy(fixedAction = FixedAction.STOPPING)
            .sessionStopped(running.keepInterruptedRouteOnStop)
        assertEquals(RoutePlanStage.IDLE, stopped.routePlanStage)
        assertTrue(stopped.routePoints.isEmpty())
        assertFalse(stopped.isSpoofingActive)
        assertEquals(FixedAction.IDLE, stopped.fixedAction)
    }

    @Test fun normalStopFailureThenRetrySuccessKeepsRouteEditable() {
        val running = starting.confirmRoute(road)
        val stopping = running.copy(fixedAction = FixedAction.STOPPING)
        // Mirrors the stop function's finally branch after an unconfirmed failure.
        val retry = stopping.copy(isSpoofingActive = false, fixedAction = FixedAction.UNCONFIRMED)
        assertTrue(retry.canStopFixed)
        assertTrue(retry.keepInterruptedRouteOnStop)
        val stopped = retry.copy(fixedAction = FixedAction.STOPPING)
            .sessionStopped(retry.keepInterruptedRouteOnStop)
        assertEquals(RoutePlanStage.READY, stopped.routePlanStage)
        assertEquals(road, stopped.routePoints)
        assertTrue(stopped.canBeginRoute)
        assertFalse(stopped.isSpoofingActive)
        assertEquals(FixedAction.IDLE, stopped.fixedAction)
    }

    @Test fun onlyConfirmedStartDisplaysRoad() {
        val running = starting.confirmRoute(road)
        assertTrue(running.isSpoofingActive)
        assertEquals(RoutePlanStage.RUNNING, running.routePlanStage)
        assertSame(road, running.routePoints)
        assertSame(running, running.routeStartFailed(true))
        assertEquals(RoutePlanStage.IDLE, running.sessionStopped().routePlanStage)
    }
}
