package com.vincenthzr.locationspoofer.data.model

data class SavedRoute(
    val name: String,
    val points: List<RoutePoint>,
    // 旧偏好中的路线没有 Room 主键，不能用名称推断它对应哪条记录。
    val id: Long? = null
)
