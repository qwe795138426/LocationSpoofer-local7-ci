package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.SavedLocation
import com.vincenthzr.locationspoofer.data.model.validMapPoint
import kotlinx.coroutines.flow.update

internal fun MainViewModel.saveCurrentLocation(name: String, selected: Pair<String, String>): Boolean {
    val state = _uiState.value
    if (state.latitudeInput != selected.first || state.longitudeInput != selected.second) return false
    val lng = state.longitudeInput.toDoubleOrNull() ?: return false
    val lat = state.latitudeInput.toDoubleOrNull() ?: return false
    if (!validMapPoint(lat, lng)) return false
    settingsRepository.addSavedLocation(
        SavedLocation(
            name,
            lat,
            lng,
            state.collectedWifiJson,
            state.collectedCellJson,
            // 此前漏了这一段，导致从定位页保存的收藏点丢失蓝牙指纹
            state.collectedBluetoothJson
        )
    )
    _uiState.update { it.copy(savedLocations = settingsRepository.getSavedLocations(), mapUndo = null) }
    return true
}

internal fun MainViewModel.parseWifiCount(wifiJson: String?): Int {
    if (wifiJson.isNullOrBlank()) return 0
    return try {
        val obj = org.json.JSONObject(wifiJson)
        val nearbyCount = obj.optJSONArray("nearbyWifi")?.length() ?: 0
        val connectedCount = if (obj.optBoolean("isConnected", false) && !obj.isNull("connectedWifi")) 1 else 0
        nearbyCount + connectedCount
    } catch (e: Exception) {
        try {
            org.json.JSONArray(wifiJson).length()
        } catch (e2: Exception) {
            0
        }
    }
}

internal fun MainViewModel.loadSavedLocation(loc: SavedLocation) {
    val wifiCount = parseWifiCount(loc.wifiJson)
    _uiState.update {
        it.copy(
            latitudeInput = loc.lat.toString(),
            longitudeInput = loc.lng.toString(),
            collectedBluetoothJson = loc.bluetoothJson,
            collectedWifiJson = loc.wifiJson,
            collectedCellJson = loc.cellJson,
            wifiApCount = wifiCount,
            wifiLoadStatus = if (wifiCount > 0) com.vincenthzr.locationspoofer.data.model.WifiLoadStatus.DONE else com.vincenthzr.locationspoofer.data.model.WifiLoadStatus.IDLE
        )
    }
}
