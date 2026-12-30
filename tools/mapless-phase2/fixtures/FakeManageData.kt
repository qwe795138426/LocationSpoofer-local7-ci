package com.vincenthzr.locationspoofer.viewmodel

import kotlinx.coroutines.CompletableDeferred

class ManageDataViewModel : androidx.lifecycle.ViewModel() {
    val environmentDao = FakeMetadataDao()
}
class FakeMetadataDao {
    var started = CompletableDeferred<Unit>()
    var gate = CompletableDeferred<Unit>()
    var rows = 1
    var fail = false
    var committed = false
    var selectionArguments: List<Any?>? = null
    suspend fun updateMetadataIfUnchanged(id: Long, lat: Double, lng: Double, placeName: String, remark: String,
        selectedWifiBssid: String?, selectedBluetoothAddress: String?, selectedCellKey: String?,
        writeSelectedWifi: Boolean, writeSelectedBluetooth: Boolean, writeSelectedCell: Boolean,
        expectedLat: Double, expectedLng: Double, expectedPlaceName: String, expectedRemark: String,
        expectedSelectedWifi: String?, expectedSelectedBluetooth: String?, expectedSelectedCell: String?): Int {
        selectionArguments = listOf(selectedWifiBssid, selectedBluetoothAddress, selectedCellKey,
            writeSelectedWifi, writeSelectedBluetooth, writeSelectedCell,
            expectedSelectedWifi, expectedSelectedBluetooth, expectedSelectedCell)
        started.complete(Unit)
        gate.await()
        if (fail) error("synthetic storage failure")
        committed = rows == 1
        return rows
    }
}
