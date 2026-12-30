package com.vincenthzr.locationspoofer.data.model

import com.vincenthzr.locationspoofer.utils.CoordinateUtils.LatLng
import com.vincenthzr.locationspoofer.utils.GeoMath
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.roundToLong

/** One traversal of the draft, including each visit's planned wait, not a live ETA. */
internal data class RouteTiming(val meters: Double, val waitSeconds: Double) {
    fun totalSeconds(speedMs: Double): Double? {
        if (!speedMs.isFinite() || speedMs <= 0.0) return null
        return (meters / speedMs + waitSeconds).takeIf { it.isFinite() && it < Long.MAX_VALUE.toDouble() }
    }
}

internal suspend fun measureDraft(points: List<RoutePoint>): RouteTiming? {
    if (points.isEmpty()) return null
    val context = currentCoroutineContext()
    var last: LatLng? = null
    var meters = 0.0
    var waits = 0.0
    for ((index, point) in points.withIndex()) {
        if (index % 512 == 0) context.ensureActive()
        if (!validMapPoint(point.lat, point.lng) || !point.waitSec.isFinite() || point.waitSec < 0.0) return null
        val here = LatLng(point.lat, point.lng)
        if (last != null) meters += GeoMath.distance(last, here)
        waits += point.waitSec
        last = here
    }
    if (!meters.isFinite() || !waits.isFinite()) return null
    return RouteTiming(meters, waits)
}

internal fun draftDuration(seconds: Double): String {
    val whole = seconds.roundToLong()
    return String.format(Locale.ROOT, "%d:%02d:%02d", whole / 3600, whole / 60 % 60, whole % 60)
}

internal fun waitText(seconds: Double): String = java.math.BigDecimal.valueOf(seconds).stripTrailingZeros().toPlainString()

internal fun parseWaitSeconds(text: String): Double? {
    val normalized = text.trim().map { c ->
        when (c) {
            '.', ',', '٫' -> '.'
            else -> c.digitToIntOrNull()?.digitToChar() ?: return null
        }
    }.joinToString("")
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() && it < Long.MAX_VALUE.toDouble() }
}

/** Unsaved editor fields retained only for the lifetime of the owning ViewModel. */
internal class RouteWaitDraft(val points: List<RoutePoint>) {
    private val pointNumber = MutableStateFlow(points.size.toString())
    private val waitValue = MutableStateFlow(points.lastOrNull()?.let { waitText(it.waitSec) }.orEmpty())
    // Only editing seconds replaces this input. A valid number can be a prefix of another (1 → 12).
    private var pending: Pair<Int, String>? = null
    val number = pointNumber.asStateFlow()
    val value = waitValue.asStateFlow()

    val index: Int? get() = pointNumber.value.toIntOrNull()?.takeIf { it in 1..points.size }?.minus(1)

    fun confirm(displayedIndex: Int, displayedSeconds: Double, apply: (Int, Double) -> Unit) {
        if (index == displayedIndex && parseWaitSeconds(waitValue.value) == displayedSeconds) {
            apply(displayedIndex, displayedSeconds)
        }
    }

    fun updateNumber(text: String) {
        pointNumber.value = text
        waitValue.value = index?.let { target ->
            pending?.takeIf { it.first == target }?.second ?: waitText(points[target].waitSec)
        }.orEmpty()
    }

    fun updateValue(text: String, displayedIndex: Int? = index) {
        if (displayedIndex == null || displayedIndex != index) return
        pending = displayedIndex to text
        waitValue.value = text
    }
}

internal val AppState.canEditWait get() = routePoints.isNotEmpty() && !routeInProgress &&
    roadPlan == null && fixedAction == FixedAction.IDLE

internal fun AppState.editWait(draft: List<RoutePoint>, index: Int, seconds: Double): AppState {
    if (!canEditWait || routePoints !== draft || index !in draft.indices ||
        !seconds.isFinite() || seconds < 0.0 || seconds >= Long.MAX_VALUE.toDouble()) return this
    if (draft[index].waitSec == seconds) return this
    val edited = draft.toMutableList()
    edited[index] = draft[index].copy(waitSec = seconds)
    return copy(routePoints = edited)
}
