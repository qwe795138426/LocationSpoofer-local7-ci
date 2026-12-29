package com.vincenthzr.locationspoofer.mapless

import com.vincenthzr.locationspoofer.utils.CoordinateUtils

/** Explicit WGS-84 input converted once to the existing UI's GCJ-02 convention. */
class ManualCoordinateSelection private constructor(
    val wgsLatitude: Double,
    val wgsLongitude: Double,
    val gcjLatitude: Double,
    val gcjLongitude: Double,
) {
    companion object {
        fun parse(latitude: String, longitude: String): ManualCoordinateSelection? {
            val entry = Wgs84Entry.parse(latitude, longitude)
            if (entry.error != Wgs84Entry.Error.NONE) return null
            val lat = entry.latitude ?: return null
            val lng = entry.longitude ?: return null
            val converted = CoordinateUtils.wgs84ToGcj02(lat, lng)
            if (!converted.lat.isFinite() || !converted.lng.isFinite() ||
                converted.lat !in -90.0..90.0 || converted.lng !in -180.0..180.0) return null
            return ManualCoordinateSelection(lat, lng, converted.lat, converted.lng)
        }
    }
}
