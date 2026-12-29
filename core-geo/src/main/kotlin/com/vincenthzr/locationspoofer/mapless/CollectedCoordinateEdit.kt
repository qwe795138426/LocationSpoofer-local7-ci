package com.vincenthzr.locationspoofer.mapless

import com.vincenthzr.locationspoofer.utils.CoordinateUtils
import java.util.Locale

/** Presentation of a stored GCJ-02 point for editing, without rounding an unchanged point. */
class CollectedCoordinateEdit(private val latitude: Double, private val longitude: Double, private val wgs84: Boolean) {
    private val displayed = if (wgs84) CoordinateUtils.gcj02ToWgs84(latitude, longitude)
        else CoordinateUtils.LatLng(latitude, longitude)
    val initialLatitude: String = if (wgs84) displayed.lat.toString() else String.format(Locale.US, "%.6f", displayed.lat)
    val initialLongitude: String = if (wgs84) displayed.lng.toString() else String.format(Locale.US, "%.6f", displayed.lng)

    fun parse(latText: String, lngText: String): CoordinateUtils.LatLng? {
        if (latText == initialLatitude && lngText == initialLongitude &&
            latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0)
            return CoordinateUtils.LatLng(latitude, longitude)
        if (wgs84) {
            val selected = ManualCoordinateSelection.parse(latText, lngText) ?: return null
            return CoordinateUtils.LatLng(selected.gcjLatitude, selected.gcjLongitude)
        }
        val lat = latText.toDoubleOrNull() ?: return null
        val lng = lngText.toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        return CoordinateUtils.LatLng(lat, lng)
    }
}
