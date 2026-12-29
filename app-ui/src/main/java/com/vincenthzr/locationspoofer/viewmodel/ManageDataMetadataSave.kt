package com.vincenthzr.locationspoofer.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Notify the caller only after the record update completed and affected exactly one row. */
internal fun ManageDataViewModel.updateManageDataMetadata(
    id: Long, lat: Double, lng: Double, placeName: String, remark: String,
    selectedWifiBssid: String?, selectedBluetoothAddress: String?, selectedCellKey: String?,
    expectedLat: Double, expectedLng: Double, expectedPlaceName: String, expectedRemark: String,
    onResult: (Boolean) -> Unit
) {
    viewModelScope.launch {
        val saved = try {
            withContext(Dispatchers.IO) {
                environmentDao.updateMetadataIfUnchanged(id, lat, lng, placeName, remark,
                    selectedWifiBssid, selectedBluetoothAddress, selectedCellKey,
                    expectedLat, expectedLng, expectedPlaceName, expectedRemark) == 1
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        onResult(saved)
    }
}
