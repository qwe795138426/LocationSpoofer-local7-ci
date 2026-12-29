package com.vincenthzr.locationspoofer.mapless

/** A deliberate WGS-84 latitude,longitude query; no geocoder or network is involved. */
object CoordinateSearch {
    fun parse(query: String): ManualCoordinateSelection? {
        val parts = query.split(',')
        if (parts.size != 2) return null
        return ManualCoordinateSelection.parse(parts[0].trim(), parts[1].trim())
    }
}
