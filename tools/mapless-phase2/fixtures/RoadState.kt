package com.vincenthzr.locationspoofer.data.model

data class RoutePoint(val lat: Double, val lng: Double, val waitSec: Double = 0.0)
enum class RoadPlanFailure { REQUEST, QUOTA, INCOMPLETE }
