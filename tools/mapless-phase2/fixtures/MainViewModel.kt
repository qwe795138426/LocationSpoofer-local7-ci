package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.AppState
import com.vincenthzr.locationspoofer.data.model.canPickMapPoint
import com.vincenthzr.locationspoofer.data.model.pickMapPoint
import com.vincenthzr.locationspoofer.data.model.validMapPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Job

/** Stand-in for the Android-dependent owner; the production pure selection reducer is real. */
class MainViewModel : androidx.lifecycle.ViewModel() {
    val _uiState = MutableStateFlow(AppState())
    val settingsRepository = FakeSavedLocationRepository()
    val environmentDao = FakeEnvironmentDao()
    var collectedSelectionJob: Job? = null
    var pinnedLocationRecordId: Long? = 1
    var evaluations = 0
    var liveUpdates = 0
    var capabilityRefreshes = 0
    var calls = 0
    var nativeCallbackRequests = 0
    var nativeSilentRequests = 0
}

internal fun MainViewModel.evaluateMockCapabilities() { capabilityRefreshes++ }

internal fun MainViewModel.confirmMapPoint(lat: Double, lng: Double, pin: Long? = null, label: String? = null): Boolean {
    collectedSelectionJob?.cancel()
    collectedSelectionJob = null
    calls++
    val before = _uiState.value
    val picked = before.pickMapPoint(lat, lng, pin, label)
    if (picked === before) return before.canPickMapPoint && validMapPoint(lat, lng)
    if (!_uiState.compareAndSet(before, picked)) return false
    pinnedLocationRecordId = pin
    if (picked.isSpoofingActive) liveUpdates++ else evaluations++
    return true
}
