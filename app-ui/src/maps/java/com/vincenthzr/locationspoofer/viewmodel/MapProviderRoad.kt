package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.RoadPlanFailure
import com.vincenthzr.locationspoofer.data.model.RoutePoint
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun classifyRoadFailure(e: Exception): RoadPlanFailure =
    if (e is com.amap.api.services.core.AMapException && e.errorCode in setOf(10003, 10012, 10013, 1800, 18000))
        RoadPlanFailure.QUOTA else RoadPlanFailure.REQUEST

internal suspend fun MainViewModel.fetchRoadPoints(points: List<RoutePoint>): List<RoutePoint>? {
    com.amap.api.services.core.ServiceSettings.updatePrivacyShow(context, true, true)
    com.amap.api.services.core.ServiceSettings.updatePrivacyAgree(context, true)

    val routeSearch = com.amap.api.services.route.RouteSearch(context)
    val allRealPoints = mutableListOf<RoutePoint>()

    for (i in 0 until points.size - 1) {
        currentCoroutineContext().ensureActive()
        // 从起点到终点，中间点作为途经点
        val start = com.amap.api.services.core.LatLonPoint(points[i].lat, points[i].lng)
        val end = com.amap.api.services.core.LatLonPoint(points[i + 1].lat, points[i + 1].lng)
        val fromAndTo = com.amap.api.services.route.RouteSearch.FromAndTo(start, end)

        // 创建驾车路线查询 (0: 速度优先，不考虑路况)
        val query = com.amap.api.services.route.RouteSearch.DriveRouteQuery(
            fromAndTo,
            com.amap.api.services.route.RouteSearch.DrivingDefault,
            null,
            null,
            ""
        )

        val result = routeSearch.calculateDriveRoute(query)
        currentCoroutineContext().ensureActive()
        val path = result?.paths?.firstOrNull() ?: return null
        val segmentPoints = mutableListOf<RoutePoint>()
        val stepEndIndices = mutableListOf<Int>()
        for (step in path.steps) {
            for (polyline in step.polyline) {
                segmentPoints.add(
                    RoutePoint(
                        polyline.latitude,
                        polyline.longitude,
                        0.0
                    )
                )
            }
            if (segmentPoints.isNotEmpty()) {
                stepEndIndices.add(segmentPoints.size - 1)
            }
        }
        if (segmentPoints.size < 2) return null
        val trafficLights = path.totalTrafficlights
        if (trafficLights > 0 && stepEndIndices.isNotEmpty()) {
            stepEndIndices.shuffled().take(trafficLights).forEach { idx ->
                segmentPoints[idx] = segmentPoints[idx].copy(waitSec = 15.0)
            }
        }
        allRealPoints.addAll(segmentPoints)
    }
    return allRealPoints.takeIf { it.size >= 2 }
}
