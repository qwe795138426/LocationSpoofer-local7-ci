package com.vincenthzr.locationspoofer.data.model

import org.junit.Assert.*
import org.junit.Test

class MapSelectionTest {
    private val draft = listOf(RoutePoint(0.0, 2.0))
    private val idle = AppState(
        isInitializing = false, latitudeInput = "1.00", longitudeInput = "0",
        pinnedCollectedLocationId = 8, pinnedLocationName = "A",
        routePlanStage = RoutePlanStage.SELECTING, routePoints = draft,
        selectedCollectionRouteId = 7, collectedWifiJson = "[1]",
        collectedCellJson = "[2]", collectedBluetoothJson = "[3]"
    )

    @Test fun browsingNeverOptsInAndDragCannotChangeActivePoint() {
        assertFalse(idle.acceptsDragPick(false))
        assertTrue(idle.acceptsDragPick(true))
        val active = idle.copy(isSpoofingActive = true)
        assertFalse(active.acceptsDragPick(true))
        val applied = active.pickMapPoint(2.0, 3.0)
        assertEquals("2.0", applied.latitudeInput)
        assertNull(applied.availableMapUndo)
    }

    @Test fun undoRestoresExactInputsAndPinWithoutChangingRouteOrFavorites() {
        val selected = idle.pickMapPoint(0.0, -180.0)
        assertNull(selected.pinnedCollectedLocationId)
        assertEquals(listOf("[]", "[]", "[]"), listOf(
            selected.collectedWifiJson, selected.collectedCellJson, selected.collectedBluetoothJson))
        val token = selected.availableMapUndo!!
        val restored = selected.undoMapPick(token)
        assertEquals("1.00", restored.latitudeInput)
        assertEquals("0", restored.longitudeInput)
        assertEquals(8L, restored.pinnedCollectedLocationId)
        assertEquals("A", restored.pinnedLocationName)
        assertEquals(7L, restored.selectedCollectionRouteId)
        assertSame(draft, restored.routePoints)
        assertSame(idle.savedLocations, restored.savedLocations)
        assertSame(restored, restored.undoMapPick(token))
    }

    @Test fun staleUndoCannotChangeNewSelectionEvenAfterReturningToSameCoordinates() {
        val a = idle.pickMapPoint(3.0, 4.0)
        val token = a.availableMapUndo!!
        val b = a.pickMapPoint(5.0, 6.0).pickMapPoint(3.0, 4.0)
        for (newer in listOf(b, a.copy(latitudeInput = "9"), a.copy(isSpoofingActive = true),
            a.copy(routePlanStage = RoutePlanStage.STARTING))) {
            assertSame(newer, newer.undoMapPick(token))
        }
    }

    @Test fun missingNonFiniteAndOutOfRangePointsAreNotSelections() {
        assertFalse(validMapPoint(null, 0.0))
        assertFalse(validMapPoint(0.0, null))
        for (value in listOf(Double.NaN, Double.POSITIVE_INFINITY, -181.0, 181.0)) {
            assertSame(idle, idle.pickMapPoint(value, 0.0))
            assertSame(idle, idle.pickMapPoint(0.0, value))
        }
        assertSame(idle, idle.pickMapPoint(-90.1, 0.0))
        assertTrue(validMapPoint(-90.0, 180.0))
        assertTrue(validMapPoint(0.0, 0.0))
    }

    @Test fun noCameraChangesDuringRouteOrSessionTransitions() {
        for (state in listOf(idle.copy(routePlanStage = RoutePlanStage.RUNNING),
            idle.copy(routePlanStage = RoutePlanStage.STARTING), idle.copy(isInitializing = true),
            idle.copy(isContinuousScanning = true), idle.copy(isStoppingCollection = true),
            idle.copy(fixedAction = FixedAction.STARTING), idle.copy(fixedAction = FixedAction.STOPPING),
            idle.copy(fixedAction = FixedAction.UNCONFIRMED))) {
            assertFalse(state.acceptsDragPick(true))
            assertSame(state, state.pickMapPoint(4.0, 5.0))
        }
    }

    @Test fun duplicateFinishDoesNotConsumeUndoOrRoundCustomCoordinates() {
        val selected = idle.pickMapPoint(0.123456789, 0.0)
        assertEquals("0.123456789", selected.latitudeInput)
        assertSame(selected, selected.pickMapPoint(0.123456789, 0.0))
        assertNotNull(selected.availableMapUndo)
    }
}
