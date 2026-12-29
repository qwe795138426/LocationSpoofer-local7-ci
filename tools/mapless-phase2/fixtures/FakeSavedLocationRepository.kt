package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.SavedLocation

/** In-memory stand-in; it does not test Android persistence. */
class FakeSavedLocationRepository {
    private val saved = mutableListOf<SavedLocation>()
    fun addSavedLocation(location: SavedLocation) { saved.add(location) }
    fun getSavedLocations(): List<SavedLocation> = saved.toList()
}
