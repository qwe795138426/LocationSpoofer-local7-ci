package com.vincenthzr.locationspoofer.data.db

import com.vincenthzr.locationspoofer.utils.CoordinateUtils.LatLng

/** Synthetic stand-in: no Android database or stored user records. */
data class CollectionRouteRecord(val id: Long, val name: String, val points: List<LatLng>) {
    fun geometry(): List<LatLng> = points
}
