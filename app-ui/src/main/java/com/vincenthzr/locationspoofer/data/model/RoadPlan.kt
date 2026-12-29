package com.vincenthzr.locationspoofer.data.model

// 每次重试都创建新实例。即使路点相同，旧请求和旧弹窗也不能处理新请求。
class RoadPlan(
    val points: List<RoutePoint>,
    val failure: RoadPlanFailure? = null,
    val result: List<RoutePoint>? = null
) {
    val pending get() = failure == null && result == null
}

enum class RoadPlanFailure { INCOMPLETE, REQUEST, QUOTA }
enum class RoadPlanChoice { CANCEL, EDIT, RETRY, STRAIGHT, START }

internal fun AppState.deferRoadStart(): AppState =
    if (roadPlan?.pending == true) copy(roadStartDeferred = true) else this

internal fun AppState.acceptsRoadPlan(plan: RoadPlan): Boolean =
    roadPlan === plan && routePlanStage == RoutePlanStage.READY && useRealRoute && routePoints == plan.points

internal fun AppState.editWaypoints(): AppState {
    if (routePlanStage != RoutePlanStage.READY || roadPlan != null) return this
    return copy(routePlanStage = RoutePlanStage.SELECTING, selectedCollectionRouteId = null)
}

internal fun AppState.clearWaypoints(confirmed: List<RoutePoint>): AppState {
    // 只清空弹窗打开时的草稿，不能误清后来载入或修改的路线。
    if (routePoints !== confirmed || routePoints.isEmpty() || roadPlan != null) return this
    if (routePlanStage != RoutePlanStage.IDLE && routePlanStage != RoutePlanStage.SELECTING) return this
    return copy(routePoints = emptyList(), routePlanStage = RoutePlanStage.SELECTING, selectedCollectionRouteId = null)
}

/** 仅消费当前请求的一次明确操作；执行启动前仍重新检查会话和权限。 */
internal fun AppState.resolveRoadPlan(plan: RoadPlan, choice: RoadPlanChoice): AppState {
    if (roadPlan !== plan) return this
    if (choice == RoadPlanChoice.CANCEL || !acceptsRoadPlan(plan)) return copy(roadPlan = null)
    if (plan.pending || (choice == RoadPlanChoice.START) != (plan.result != null)) return this
    return when (choice) {
        RoadPlanChoice.EDIT -> copy(roadPlan = null).editWaypoints()
        RoadPlanChoice.STRAIGHT -> copy(roadPlan = null, useRealRoute = false)
        RoadPlanChoice.START, RoadPlanChoice.RETRY, RoadPlanChoice.CANCEL -> copy(roadPlan = null)
    }
}
