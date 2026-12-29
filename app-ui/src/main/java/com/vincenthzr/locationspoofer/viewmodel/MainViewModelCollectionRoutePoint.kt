package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.RoutePoint
import com.vincenthzr.locationspoofer.data.model.validMapPoint
import com.vincenthzr.locationspoofer.utils.CoordinateUtils.LatLng
import com.vincenthzr.locationspoofer.utils.GeoMath

enum class CollectionPointResult { ADDED, BUSY, TOO_CLOSE, INVALID }

/** Add to the current drawing only, with the same two-metre spacing as the map workflow. */
internal fun MainViewModel.addCollectionRoutePoint(lat: Double, lng: Double): CollectionPointResult {
    if (!validMapPoint(lat, lng)) return CollectionPointResult.INVALID
    while (true) {
        val before = _uiState.value
        if (!before.isRouteCollection || !before.isDrawingCollectionRoute ||
            before.isContinuousScanning || before.isStoppingCollection) return CollectionPointResult.BUSY
        val previous = before.collectionRoutePoints.lastOrNull()
        if (previous != null && GeoMath.distance(LatLng(previous.lat, previous.lng), LatLng(lat, lng)) < 2.0)
            return CollectionPointResult.TOO_CLOSE
        val after = before.copy(collectionRoutePoints = before.collectionRoutePoints + RoutePoint(lat, lng))
        if (_uiState.compareAndSet(before, after)) return CollectionPointResult.ADDED
    }
}
