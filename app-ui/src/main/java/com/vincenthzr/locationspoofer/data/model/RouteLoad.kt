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
