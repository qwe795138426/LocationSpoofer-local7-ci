package com.vincenthzr.locationspoofer.utils

// 只为编译未调用的方法提供类型；回归不执行设备或地理计算。
object CoordinateUtils { class LatLng(val lat: Double, val lng: Double) }
object GeoMath {
    fun distance(a: CoordinateUtils.LatLng, b: CoordinateUtils.LatLng): Double =
        throw AssertionError("Unexpected call outside backup import")
}

object AltitudeModel { const val DEFAULT_VARIATION_M = 0 }
object MotionRealism {
    const val DEFAULT_LEVEL_ID = 0
    const val DEFAULT_SPEED_FLUCTUATION_PCT = 0
}
