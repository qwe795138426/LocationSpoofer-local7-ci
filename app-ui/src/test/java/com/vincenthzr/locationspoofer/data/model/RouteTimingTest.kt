package com.vincenthzr.locationspoofer.data.model

import com.vincenthzr.locationspoofer.utils.CoordinateUtils.LatLng
import com.vincenthzr.locationspoofer.utils.RoutePath
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RouteTimingTest {
    private val points = listOf(RoutePoint(0.0, 0.0, 2.5), RoutePoint(0.0, 0.001, 15.0), RoutePoint(0.0, 0.0, 3.0))
    private val draft = AppState(isInitializing = false, routePlanStage = RoutePlanStage.READY, routePoints = points)

    @Test fun onePassIncludesStartAndEndWaitAndUsesSelectedSpeed() = runBlocking {
        val result = measureDraft(points)!!
        assertEquals(222.639, result.meters, 0.001)
        assertEquals(20.5, result.waitSeconds, 0.0)
        for (mode in SimMode.entries) {
            val state = draft.copy(routeSimMode = mode, customSpeedMs = 2.5)
            val speed = if (mode == SimMode.CUSTOM) 2.5 else mode.speedMs
            if (speed == 0.0) assertNull(result.totalSeconds(state.routeDisplaySpeedMs))
            else assertEquals(result.meters / speed + 20.5, result.totalSeconds(state.routeDisplaySpeedMs)!!, 1e-8)
        }
        assertEquals("1:00:00", draftDuration(3599.7))
        assertEquals("26:00:01", draftDuration(93601.0))
    }

    @Test fun fullGeometryNotSampledPinsOrEndpointDistance() = runBlocking {
        val long = List(2049) { RoutePoint(if (it % 2 == 0) 0.0 else 0.001, 0.0, if (it == 17) 1.25 else 0.0) }
        val timing = measureDraft(long)!!
        assertEquals(RoutePath(long.map { LatLng(it.lat, it.lng) }).totalDistance, timing.meters, 1e-7)
        assertTrue(timing.meters > 200000)
        assertEquals(1.25, timing.waitSeconds, 0.0)
    }

    @Test fun dateLineAndRepeatedVisitsUseShortArcAndNoImplicitReturn() = runBlocking {
        val path = listOf(RoutePoint(0.0, 179.999), RoutePoint(0.0, -179.999), RoutePoint(0.0, -179.999, 5.0))
        val timing = measureDraft(path)!!
        assertEquals(222.639, timing.meters, 0.001)
        assertEquals(5.0, timing.waitSeconds, 0.0)
        assertEquals(2.5, measureDraft(points.take(1))!!.totalSeconds(1.0)!!, 0.0)
    }

    @Test fun editOnlyOneVisitThenReverseAndSaveWithoutChangingOriginal() = runBlocking {
        val source = SavedRoute("original", points, 42)
        val fixed = draft.copy(savedRoutes = listOf(source), isSpoofingActive = true,
            pinnedCollectedLocationId = 12, selectedCollectionRouteId = 17)
        val edited = fixed.editWait(points, 2, 4.75)
        assertEquals(fixed.copy(routePoints = listOf(points[0], points[1], points[2].copy(waitSec = 4.75))), edited)
        assertEquals(3.0, source.points.last().waitSec, 0.0)
        val reversed = edited.editWaypoints().reverseWaypoints(edited.routePoints)
        assertEquals(listOf(4.75, 15.0, 2.5), reversed.routePoints.map { it.waitSec })
        assertEquals(22.25, measureDraft(reversed.routePoints)!!.waitSeconds, 0.0)
        val saved = RouteSave(reversed.routePoints)
        saved.submit("return") { _, copy -> assertEquals(reversed.routePoints, copy) }
        assertEquals(RouteSaveStatus.SAVED, saved.state.value)
        assertEquals(0.0, reversed.editWait(reversed.routePoints, 0, 0.0).routePoints.first().waitSec, 0.0)
    }

    @Test fun staleAndBusyEditsAreNoOps() {
        assertSame(draft, draft.editWait(points.toList(), 1, 4.0))
        assertSame(draft, draft.editWait(points, -1, 4.0))
        assertSame(draft, draft.editWait(points, points.size, 4.0))
        for (busy in listOf(draft.copy(roadPlan = RoadPlan(points)), draft.copy(fixedAction = FixedAction.UNCONFIRMED),
            draft.copy(routePlanStage = RoutePlanStage.STARTING), draft.copy(routePlanStage = RoutePlanStage.RUNNING))) {
            assertSame(busy, busy.editWait(points, 0, 7.0))
        }
    }

    @Test fun decimalInputAndInvalidValues() = runBlocking {
        for (text in listOf("2.5", " 2,5 ", "٢٫٥")) assertEquals(2.5, parseWaitSeconds(text)!!, 0.0)
        for (text in listOf("", "-1", "NaN", "Infinity", "1:20", "1.2.3", "1e8")) assertNull(parseWaitSeconds(text))
        assertEquals("2.5", waitText(2.5))
        assertNull(measureDraft(emptyList()))
        for (bad in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertSame(draft, draft.editWait(points, 0, bad))
            assertNull(measureDraft(listOf(points.first().copy(waitSec = bad))))
            assertNull(measureDraft(points)!!.totalSeconds(bad))
        }
    }
}
