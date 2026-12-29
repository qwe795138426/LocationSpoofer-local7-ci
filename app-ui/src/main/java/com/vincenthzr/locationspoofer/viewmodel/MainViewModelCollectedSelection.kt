package com.vincenthzr.locationspoofer.viewmodel

import androidx.lifecycle.viewModelScope
import com.vincenthzr.locationspoofer.data.model.canPickMapPoint
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun MainViewModel.selectCollectedLocation(locationId: Long, onResult: (Boolean) -> Unit = {}) {
    collectedSelectionJob?.cancel()
    collectedSelectionJob = null
    val before = _uiState.value
    if (!before.canPickMapPoint) {
        onResult(false)
        return
    }
    collectedSelectionJob = viewModelScope.launch {
        val record = try {
            withContext(Dispatchers.IO) { environmentDao.getCompleteLocationById(locationId) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            collectedSelectionJob = null
            onResult(false)
            return@launch
        }
        val current = _uiState.value
        val unchanged = current.canPickMapPoint && current.latitudeInput == before.latitudeInput &&
            current.longitudeInput == before.longitudeInput && current.mapConfirmedPoint === before.mapConfirmedPoint &&
            current.pinnedCollectedLocationId == before.pinnedCollectedLocationId &&
            current.selectedCollectionRouteId == before.selectedCollectionRouteId &&
            current.isSpoofingActive == before.isSpoofingActive
        if (record == null || !unchanged) {
            collectedSelectionJob = null
            onResult(false)
            return@launch
        }
        val name = when {
            record.location.remark.isNotBlank() -> record.location.remark
            record.location.placeName.isNotBlank() -> record.location.placeName
            else -> String.format(Locale.US, "(%.5f, %.5f)", record.location.lat, record.location.lng)
        }
        val alreadySelected = current.latitudeInput.toDoubleOrNull() == record.location.lat &&
            current.longitudeInput.toDoubleOrNull() == record.location.lng &&
            current.pinnedCollectedLocationId == locationId && current.pinnedLocationName == name
        // Clear before confirmMapPoint: it cancels other pending collected-point lookups.
        collectedSelectionJob = null
        val accepted = confirmMapPoint(record.location.lat, record.location.lng, locationId, name)
        if (accepted) {
            _uiState.update { it.copy(selectedCollectionRouteId = null) }
            if (alreadySelected) evaluateMockCapabilities()
        }
        onResult(accepted)
    }
}
