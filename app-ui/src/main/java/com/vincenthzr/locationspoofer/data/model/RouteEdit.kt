package com.vincenthzr.locationspoofer.data.model

/** A loaded draft can share its list with a bookmark. Never reverse it in place. */
internal val AppState.canReverseWaypoints: Boolean
    get() = routePoints.size >= 2 && roadPlan == null && fixedAction == FixedAction.IDLE &&
        (routePlanStage == RoutePlanStage.IDLE || routePlanStage == RoutePlanStage.SELECTING)

internal fun AppState.reverseWaypoints(displayed: List<RoutePoint>): AppState {
    if (!canReverseWaypoints || routePoints !== displayed) return this
    return copy(routePoints = routePoints.reversed(), selectedCollectionRouteId = null)
}
