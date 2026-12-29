package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection
import kotlinx.coroutines.flow.update

/** Selection only: the existing fixed-start path remains responsible for starting. */
internal fun MainViewModel.acceptManualWgs84(selection: ManualCoordinateSelection): Boolean {
    if (!_uiState.value.canStartFixed || _uiState.value.isContinuousScanning || _uiState.value.isStoppingCollection) return false
    pinnedLocationRecordId = null
    _uiState.update {
        it.copy(
            latitudeInput = selection.gcjLatitude.toString(),
            longitudeInput = selection.gcjLongitude.toString(),
            selectedCollectionRouteId = null,
            pinnedCollectedLocationId = null,
            pinnedLocationName = null,
            mapUndo = null,
            showCoordinateError = false,
        )
    }
    evaluateMockCapabilities()
    return true
}
