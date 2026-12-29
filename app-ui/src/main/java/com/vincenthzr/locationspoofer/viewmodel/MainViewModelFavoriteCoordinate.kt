package com.vincenthzr.locationspoofer.viewmodel

import kotlinx.coroutines.flow.update

/** Replace associated favorites in one list write, retaining snapshots without a source ID. */
internal fun MainViewModel.syncFavoriteCoordinateIfExists(locationId: Long, newLat: Double, newLng: Double) {
    val saved = settingsRepository.getSavedLocations()
    if (saved.none { it.sourceLocationId == locationId && (it.lat != newLat || it.lng != newLng) }) return
    val updated = saved.map { location ->
        if (location.sourceLocationId == locationId) location.copy(lat = newLat, lng = newLng) else location
    }
    settingsRepository.setSavedLocations(updated)
    _uiState.update { it.copy(savedLocations = updated) }
}
