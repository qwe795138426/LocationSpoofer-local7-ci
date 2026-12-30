package com.vincenthzr.locationspoofer.data.model

import com.vincenthzr.locationspoofer.data.db.CollectionRouteRecord

/** Keep the displayed record, not a list index or a possibly non-unique name. */
internal sealed interface RouteSource {
    val name: String
    val points: List<RoutePoint>

    class Saved(val route: SavedRoute) : RouteSource {
        fun isCurrent(state: AppState) = route in state.savedRoutes
        override val name get() = route.name
        override val points get() = route.points
    }

    class Collected(val record: CollectionRouteRecord) : RouteSource {
        override val name get() = record.name
        override val points by lazy { record.geometry().map { RoutePoint(it.lat, it.lng) } }
    }
}

/** Keep all historical matches, even when their contents are identical. */
internal fun List<SavedRoute>.forSaveCheck(attemptedName: String) = filter { it.name == attemptedName }

internal sealed interface RouteComparison {
    data object Same : RouteComparison
    data object Unreadable : RouteComparison
    data object DifferentCount : RouteComparison
    // Zero-based indices of the first difference in each category.
    data class Different(val position: Int?, val wait: Int?) : RouteComparison
}

internal fun compareSavedPoints(draft: List<RoutePoint>, saved: List<RoutePoint>): RouteComparison {
    if (saved.isEmpty() || draft.isEmpty()) return RouteComparison.Unreadable
    if (draft.size != saved.size) return RouteComparison.DifferentCount
    var position: Int? = null
    var wait: Int? = null
    for (index in draft.indices) {
        val a = draft[index]
        val b = saved[index]
        if (!validMapPoint(a.lat, a.lng) || !validMapPoint(b.lat, b.lng) ||
            !a.waitSec.isFinite() || a.waitSec < 0 || !b.waitSec.isFinite() || b.waitSec < 0
        ) return RouteComparison.Unreadable
        if (position == null && (a.lat != b.lat || a.lng != b.lng)) position = index
        if (wait == null && a.waitSec != b.waitSec) wait = index
    }
    return if (position == null && wait == null) RouteComparison.Same else RouteComparison.Different(position, wait)
}

internal enum class LoadDecision { BUSY, STALE, INVALID, CONFIRM, LOAD }

internal class RouteLoad(state: AppState, val source: RouteSource) {
    private val draft = state.routePoints
    private val stage = state.routePlanStage
    private val selection = state.selectedCollectionRouteId
    val draftSize get() = draft.size

    fun decision(current: AppState, collection: CollectionRouteRecord?, confirmed: Boolean): LoadDecision {
        if (current.routeInProgress || current.roadPlan != null || current.fixedAction != FixedAction.IDLE)
            return LoadDecision.BUSY
        if (current.routePoints !== draft || current.routePlanStage != stage ||
            current.selectedCollectionRouteId != selection) return LoadDecision.STALE
        when (source) {
            is RouteSource.Saved -> if (!source.isCurrent(current)) return LoadDecision.STALE
            is RouteSource.Collected -> if (source.record != collection) return LoadDecision.STALE
        }
        val points = source.points
        if (points.isEmpty() || points.any {
            it.lat !in -90.0..90.0 || it.lng !in -180.0..180.0 || !it.waitSec.isFinite() || it.waitSec < 0
        }) return LoadDecision.INVALID
        return if (!confirmed && draft.isNotEmpty() && draft != points) LoadDecision.CONFIRM
        else LoadDecision.LOAD
    }

    // Called only after decision() on the same immutable state snapshot.
    fun loaded(current: AppState): AppState {
        val collected = source as? RouteSource.Collected
        val points = source.points
        val next = current.copy(
            routePoints = points,
            selectedCollectionRouteId = collected?.record?.id,
            routePlanStage = if (points.size == 1) RoutePlanStage.SELECTING else RoutePlanStage.READY,
            useRealRoute = collected == null && current.useRealRoute
        )
        // A preview must not move the active fixed point or unpin its environment.
        if (collected == null || current.isSpoofingActive) return next
        return next.copy(
            pinnedCollectedLocationId = null, pinnedLocationName = null,
            latitudeInput = points.first().lat.toString(), longitudeInput = points.first().lng.toString()
        )
    }
}
