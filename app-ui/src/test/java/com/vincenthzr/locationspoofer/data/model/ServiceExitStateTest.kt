package com.vincenthzr.locationspoofer.data.model

import com.vincenthzr.locationspoofer.data.repository.ServiceSnapshot
import org.junit.Assert.*
import org.junit.Test

class ServiceExitStateTest {
    private val active = AppState(isInitializing = false, isSpoofingActive = true,
        routePlanStage = RoutePlanStage.RUNNING, routePoints = listOf(RoutePoint(1.0, 2.0), RoutePoint(2.0, 3.0)))

    @Test fun destroyedServiceKeepsStopAndDraftWithoutClaimingCleanup() {
        val after = active.serviceExited(ServiceSnapshot(4, false))
        assertEquals(FixedAction.UNCONFIRMED, after.fixedAction)
        assertFalse(after.isSpoofingActive)
        assertTrue(after.canStopFixed)
        assertFalse(after.canStartFixed)
        assertSame(active.routePoints, after.routePoints)
        assertEquals(RoutePlanStage.RUNNING, after.routePlanStage)
    }

    @Test fun stoppingAfterServiceExitKeepsInterruptedRouteEditable() {
        val interrupted = active.serviceExited(ServiceSnapshot(4, false))
        assertTrue(interrupted.keepInterruptedRouteOnStop)
        val stopped = interrupted.copy(fixedAction = FixedAction.STOPPING)
            .sessionStopped(interrupted.keepInterruptedRouteOnStop)
        assertFalse(stopped.isSpoofingActive)
        assertEquals(FixedAction.IDLE, stopped.fixedAction)
        assertEquals(RoutePlanStage.READY, stopped.routePlanStage)
        assertEquals(active.routePoints, stopped.routePoints)
    }

    @Test fun interruptedSinglePointRemainsEditable() {
        val interrupted = active.copy(routePoints = active.routePoints.take(1))
            .serviceExited(ServiceSnapshot(4, false))
        val stopped = interrupted.copy(fixedAction = FixedAction.STOPPING)
            .sessionStopped(interrupted.keepInterruptedRouteOnStop)
        assertEquals(RoutePlanStage.SELECTING, stopped.routePlanStage)
        assertEquals(interrupted.routePoints, stopped.routePoints)
    }

    @Test fun failedStopRetainsRouteForRetry() {
        val interrupted = active.serviceExited(ServiceSnapshot(4, false))
        val stopping = interrupted.copy(fixedAction = FixedAction.STOPPING)
        // Mirrors stopSpoofing's finally branch when cleanup cannot be confirmed.
        val retry = stopping.copy(isSpoofingActive = false, fixedAction = FixedAction.UNCONFIRMED)
        assertTrue(retry.canStopFixed)
        assertTrue(retry.keepInterruptedRouteOnStop)
        assertEquals(active.routePoints, retry.routePoints)
    }

    @Test fun preserveOnlyForUnconfirmedInterruptedRunningRoute() {
        assertFalse(active.keepInterruptedRouteOnStop)
        assertFalse(active.copy(isSpoofingActive = false, routePlanStage = RoutePlanStage.STARTING,
            fixedAction = FixedAction.UNCONFIRMED).keepInterruptedRouteOnStop)
        assertFalse(active.copy(isSpoofingActive = false, fixedAction = FixedAction.IDLE).keepInterruptedRouteOnStop)
    }

    @Test fun initialAbsentNewInstanceOrOngoingTransitionsDoNotTriggerExit() {
        for (snapshot in listOf(ServiceSnapshot(0, false), ServiceSnapshot(5, true)))
            assertSame(active, active.serviceExited(snapshot))
        for (state in listOf(active.copy(isInitializing = true), active.copy(fixedAction = FixedAction.STOPPING),
            active.copy(fixedAction = FixedAction.STARTING), active.copy(isSpoofingActive = false)))
            assertSame(state, state.serviceExited(ServiceSnapshot(4, false)))
    }
}
