package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.RoadPlanFailure
import com.vincenthzr.locationspoofer.data.model.RoutePoint

/** No provider is configured; the existing road-plan dialog offers the straight-route fallback. */
internal fun classifyRoadFailure(e: Exception): RoadPlanFailure = RoadPlanFailure.REQUEST
internal suspend fun MainViewModel.fetchRoadPoints(points: List<RoutePoint>): List<RoutePoint>? = null
