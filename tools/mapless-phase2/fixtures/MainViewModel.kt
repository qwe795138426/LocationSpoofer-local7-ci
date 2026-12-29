package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.AppState
import com.vincenthzr.locationspoofer.data.model.canPickMapPoint
import com.vincenthzr.locationspoofer.data.model.pickMapPoint
import com.vincenthzr.locationspoofer.data.model.validMapPoint
import kotlinx.coroutines.flow.MutableStateFlow

/** Stand-in for the Android-dependent owner; the production pure selection reducer is real. */
class MainViewModel {
    val _uiState = MutableStateFlow(AppState())
    val settingsRepository = FakeSavedLocationRepository()
    var pinnedLocationRecordId: Long? = 1
    var evaluations = 0
    var liveUpdates = 0
    var calls = 0
    var nativeCallbackRequests = 0
    var nativeSilentRequests = 0
}

internal fun MainViewModel.confirmMapPoint(lat: Double, lng: Double): Boolean {
    calls++
    val before = _uiState.value
    val picked = before.pickMapPoint(lat, lng)
    if (picked === before) return before.canPickMapPoint && validMapPoint(lat, lng)
    if (!_uiState.compareAndSet(before, picked)) return false
    pinnedLocationRecordId = null
    if (picked.isSpoofingActive) liveUpdates++ else evaluations++
    return true
}
