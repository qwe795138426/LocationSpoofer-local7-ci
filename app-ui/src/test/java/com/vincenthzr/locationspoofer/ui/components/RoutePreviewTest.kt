package com.vincenthzr.locationspoofer.ui.components

import com.vincenthzr.locationspoofer.data.model.RoutePoint
import com.vincenthzr.locationspoofer.data.model.SavedRoute
import com.vincenthzr.locationspoofer.data.model.matchingRoutes
import java.lang.reflect.Proxy
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class RoutePreviewTest {
    @Test fun budgetsAdaptToHeapAndDensity() {
        assertEquals(2 shl 20, RoutePreview.cacheBudget(64L shl 20))
        assertEquals(8 shl 20, RoutePreview.cacheBudget(512L shl 20))
        assertEquals(96, RoutePreview.pinBudget(256L shl 20, 3f))
        val limited = RoutePreview.pinBudget(96L shl 20, 4f)
        assertTrue(limited < 64)
        val pins = RoutePreview.indices(1000, false, limited)
        assertTrue(pins.size <= limited)
        assertEquals(999, pins.last())
    }
    private fun straight(n: Int) = List(n) { RoutePoint(30.0, 110.0 + it * 0.00001) }

    @Test fun endpointsAndOriginalNumbers() {
        for (n in listOf(0, 1, 2, 63, 64, 65, 126, 127, 128, 1000, 10000, 1000000)) {
            val pins = RoutePreview.indices(n, false)
            assertTrue(pins.size <= RoutePreview.MAX_PINS)
            if (n <= RoutePreview.MAX_PINS) assertEquals((0 until n).toList(), pins)
            if (n >= 2) {
                assertEquals(0, pins.first())
                assertEquals(n - 1, pins.last())
                assertEquals(listOf(0, n - 1), RoutePreview.indices(n, true))
                assertTrue(pins.zipWithNext().all { (a, b) -> a < b })
            }
        }
    }

    @Test fun longLineRetainsWaitsPinsTurnsAndOriginalData() = runBlocking {
        val points = straight(10000).toMutableList()
        points[123] = points[123].copy(waitSec = 5.0)
        points[987] = points[987].copy(lat = 30.0002)
        val original = points.toList()
        val pins = RoutePreview.indices(points.size, false)
        val line = RoutePreview.line(points, pins)
        assertTrue(line.size < 300)
        for (i in pins + listOf(123, 987)) assertTrue((points[i].lat to points[i].lng) in line)
        assertEquals(original, points)
        println("10000-point mostly straight preview: ${line.size} vertices, ${pins.size} pins")
    }

    @Test fun distinctCornersAndDatelineAreNotSmoothedAway() = runBlocking {
        val points = List(1024) { RoutePoint(40.0 + (it % 2) * 0.001, it * 0.0001) }.toMutableList()
        points[55] = RoutePoint(40.0, 179.99)
        points[56] = RoutePoint(40.0, -179.99)
        assertEquals(points.map { it.lat to it.lng }, RoutePreview.line(points, listOf(0, points.lastIndex)))
    }

    @Test fun smallDraftAndRepeatedCoordinates() = runBlocking {
        for (n in listOf(0, 1, 40, 511)) {
            val points = straight(n)
            assertEquals(points.map { it.lat to it.lng }, RoutePreview.line(points, RoutePreview.indices(n, false)))
        }
        val same = List(2048) { RoutePoint(1.0, 2.0) }
        assertTrue(RoutePreview.line(same, listOf(0, same.lastIndex)).all { it == 1.0 to 2.0 })
    }

    @Test fun reversingEqualLengthDraftMovesExistingPinsAndRedrawsLine() = runBlocking {
        val positions = mutableMapOf<String, Pair<Double, Double>>()
        var line: Any? = null
        val map = Proxy.newProxyInstance(AppMapController::class.java.classLoader, arrayOf(AppMapController::class.java)) { _, method, args ->
            when (method.name) {
                "addPolyline" -> { line = args[0]; MapOverlay {} }
                "addMarker" -> {
                    val label = args[2] as String
                    check(label !in positions)
                    positions[label] = (args[0] as Double) to (args[1] as Double)
                    object : AppMapMarker {
                        override fun setPosition(lat: Double, lng: Double) { positions[label] = lat to lng }
                        override fun remove() { positions.remove(label) }
                    }
                }
                else -> error("Unexpected redraw: ${method.name}")
            }
        } as AppMapController
        val layer = RouteLayer(map)
        val original = straight(4)
        for (draft in listOf(original, original.reversed())) {
            val pins = RoutePreview.indices(draft.size, false)
            layer.render(draft, pins, RoutePreview.line(draft, pins), "start", "end")
            val expected = draft.map { it.lat to it.lng }
            assertEquals(expected, line)
            assertEquals(expected, listOf("start", "2", "3", "end").map { positions[it] })
        }
    }

    @Test fun manyEditsDoNotRebuildTheBackground() = runBlocking {
        var created = 0
        var attached = 0
        var lines = 0
        var moves = 0
        val map = Proxy.newProxyInstance(AppMapController::class.java.classLoader, arrayOf(AppMapController::class.java)) { _, method, _ ->
            when (method.name) {
                "addPolyline" -> { lines++; MapOverlay { lines-- } }
                "addMarker" -> {
                    created++
                    attached++
                    object : AppMapMarker {
                        override fun setPosition(lat: Double, lng: Double) { moves++ }
                        override fun remove() { attached-- }
                    }
                }
                else -> error("Unexpected full redraw: ${method.name}")
            }
        } as AppMapController
        val layer = RouteLayer(map)
        val all = straight(1100)
        suspend fun draw(n: Int) {
            val points = all.take(n)
            val pins = RoutePreview.indices(n, false)
            layer.render(points, pins, RoutePreview.line(points, pins), "start", "end")
            assertEquals(pins.size, attached)
            assertEquals(if (n >= 2) 1 else 0, lines)
        }
        draw(1000)
        val before = created
        for (n in 1001..1100) draw(n)
        val baseline = (1001..1100).sum()
        println("100 appends: baseline=$baseline, marker creations=${created-before}, moves=$moves")
        assertTrue(created - before < 160)
        assertTrue(moves >= 100)
        draw(2); draw(1); draw(0)
        layer.position(1.0, 2.0, "live")
        layer.position(2.0, 3.0, "live")
        assertEquals(1, attached)
        layer.position(null, null, "live")
        assertEquals(0, attached)
    }

    @Test fun querySupportsDuplicateNamesExactIdAndLegacyRows() {
        val list = listOf(SavedRoute("River", emptyList(), 12L), SavedRoute("River", emptyList(), 123L), SavedRoute("河岸", emptyList()))
        assertSame(list, list.matchingRoutes("  "))
        assertEquals(list.take(2), list.matchingRoutes(" riV "))
        assertEquals(list.take(1), list.matchingRoutes("#12"))
        assertEquals(list.takeLast(1), list.matchingRoutes("河"))
        assertTrue(list.matchingRoutes("#1").isEmpty())
    }
}
