package com.vincenthzr.locationspoofer.data.model

internal val AppState.canBeginRoute: Boolean get() = routePlanStage == RoutePlanStage.READY &&
    roadPlan == null && routePoints.size >= 2 && canStartFixed && !isContinuousScanning && !isStoppingCollection

internal fun AppState.confirmRoute(points: List<RoutePoint>): AppState {
    if (routePlanStage != RoutePlanStage.STARTING || fixedAction != FixedAction.IDLE) return this
    return copy(
        routePlanStage = RoutePlanStage.RUNNING,
        routePoints = points,
        latitudeInput = points.first().lat.toString(),
        longitudeInput = points.first().lng.toString(),
        isSpoofingActive = true
    )
}

internal fun AppState.routeStartFailed(needsStop: Boolean): AppState {
    if (routePlanStage != RoutePlanStage.STARTING || fixedAction != FixedAction.IDLE) return this
    return if (needsStop) copy(fixedAction = FixedAction.UNCONFIRMED)
    else copy(routePlanStage = RoutePlanStage.READY)
}

/** Capture before STOPPING replaces UNCONFIRMED. */
internal val AppState.keepInterruptedRouteOnStop: Boolean
    get() = routePlanStage == RoutePlanStage.RUNNING && !isSpoofingActive && fixedAction == FixedAction.UNCONFIRMED

internal fun AppState.sessionStopped(keepInterruptedRoute: Boolean = false): AppState {
    val stopped = copy(isSpoofingActive = false, fixedAction = FixedAction.IDLE)
    return when (routePlanStage) {
        RoutePlanStage.STARTING -> stopped.copy(routePlanStage = RoutePlanStage.READY)
        RoutePlanStage.RUNNING -> if (keepInterruptedRoute) {
            stopped.copy(routePlanStage = if (routePoints.size >= 2) RoutePlanStage.READY else RoutePlanStage.SELECTING)
        } else stopped.copy(routePlanStage = RoutePlanStage.IDLE,
            routePoints = emptyList(), routeRunMode = RouteRunMode.LOOP, selectedCollectionRouteId = null)
        else -> stopped
    }
}
