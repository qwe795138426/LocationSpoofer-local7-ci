package com.vincenthzr.locationspoofer.ui.components

import com.vincenthzr.locationspoofer.data.model.RoutePoint
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.abs

/** Display geometry only. Never feed the preview back to the editor, persistence or playback. */
internal object RoutePreview {
    const val MAX_PINS = 96
    fun pinBudget(heapBytes: Long, density: Float): Int {
        val bytes = (32 * density).toInt().coerceAtLeast(1) * (44 * density).toInt().coerceAtLeast(1) * 4
        return (cacheBudget(heapBytes) / bytes).coerceIn(32, MAX_PINS)
    }

    fun cacheBudget(heapBytes: Long) = (heapBytes / 40).coerceIn(2L shl 20, 8L shl 20).toInt()

    // Stable stride: appending one point moves the end pin, not every numbered pin.
    fun indices(size: Int, endpointsOnly: Boolean, budget: Int = MAX_PINS): List<Int> {
        if (size <= 1) return List(size) { it }
        if (endpointsOnly) return listOf(0, size - 1)
        val stride = (size - 2) / (budget.coerceIn(2, MAX_PINS) - 1) + 1
        return buildList {
            for (i in 0 until size - 1 step stride) add(i)
            add(size - 1)
        }
    }

    // Bounded-window Douglas-Peucker. Use raw degrees conservatively in both axes (~0.45 m).
    // Never bridge a dateline crossing, long jump, wait point or numbered pin.
    suspend fun line(points: List<RoutePoint>, pins: List<Int>): List<Pair<Double, Double>> {
        if (points.size < 512) return points.map { it.lat to it.lng }
        val context = currentCoroutineContext()
        val result = ArrayList<Pair<Double, Double>>()
        fun segment(start: Int, end: Int) {
            val a = points[start]
            val b = points[end]
            val dx = b.lng - a.lng
            val dy = b.lat - a.lat
            val length2 = dx * dx + dy * dy
            var worst = 0.000004 * 0.000004
            var split = -1
            for (i in start + 1 until end) {
                val x = points[i].lng - a.lng
                val y = points[i].lat - a.lat
                val t = if (length2 == 0.0) 0.0 else ((x * dx + y * dy) / length2).coerceIn(0.0, 1.0)
                val ex = x - t * dx
                val ey = y - t * dy
                val error = ex * ex + ey * ey
                if (error > worst) {
                    worst = error
                    split = i
                }
            }
            if (split >= 0) {
                segment(start, split)
                segment(split, end)
            } else result.add(b.lat to b.lng)
        }
        result.add(points.first().lat to points.first().lng)
        var start = 0
        for (pin in pins.drop(1)) {
            while (start < pin) {
                context.ensureActive()
                var end = start + 1
                while (end < pin && end - start < 96 && points[end].waitSec == 0.0 &&
                    abs(points[end].lng - points[start].lng) < 0.01 &&
                    abs(points[end].lat - points[start].lat) < 0.01 &&
                    abs(points[end + 1].lng - points[start].lng) < 0.01 &&
                    abs(points[end + 1].lat - points[start].lat) < 0.01
                ) end++
                segment(start, end)
                start = end
            }
        }
        return result
    }
}

/** Owned by one map and one static background. UI thread only. */
internal class RouteLayer(private val map: AppMapController) {
    private class Pin(val marker: AppMapMarker, var point: RoutePoint)
    private val markers = mutableMapOf<Pair<MarkerType, String>, Pin>()
    private var polyline: MapOverlay? = null
    private var live: AppMapMarker? = null

    fun render(points: List<RoutePoint>, pins: List<Int>, line: List<Pair<Double, Double>>, start: String, end: String) {
        val next = if (line.size >= 2) map.addPolyline(line, 0xff388bfd.toInt(), 8f) else null
        polyline?.remove()
        polyline = next
        val keep = mutableSetOf<Pair<MarkerType, String>>()
        for (index in pins) {
            val key = when (index) {
                0 -> MarkerType.GREEN to start
                points.lastIndex -> MarkerType.RED to end
                else -> MarkerType.DEFAULT to (index + 1).toString()
            }
            keep.add(key)
            val point = points[index]
            val old = markers[key]
            if (old == null) {
                markers[key] = Pin(map.addMarker(point.lat, point.lng, key.second, key.first), point)
            } else if (old.point != point) {
                old.marker.setPosition(point.lat, point.lng)
                old.point = point
            }
        }
        for (key in markers.keys - keep) markers.remove(key)?.marker?.remove()
    }

    fun position(lat: Double?, lng: Double?, label: String) {
        if (lat == null || lng == null) {
            live?.remove()
            live = null
        } else {
            live?.setPosition(lat, lng) ?: run { live = map.addMarker(lat, lng, label, MarkerType.ORANGE) }
        }
    }
}
