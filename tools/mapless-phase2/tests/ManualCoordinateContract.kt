package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.FixedAction
import com.vincenthzr.locationspoofer.data.model.WifiLoadStatus
import com.vincenthzr.locationspoofer.data.model.availableMapUndo
import com.vincenthzr.locationspoofer.data.model.undoMapPick
import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection
import com.vincenthzr.locationspoofer.maplessui.ManualCoordinateViewModel
import com.vincenthzr.locationspoofer.maplessui.capturedSelection
import com.vincenthzr.locationspoofer.ui.components.mapless.ManualCoordinateForMainViewModel
import com.vincenthzr.locationspoofer.utils.CoordinateUtils

fun main() {
    check(ManualCoordinateSelection.parse("NaN", "0") == null)
    check(ManualCoordinateSelection.parse("90.000000000000000001", "0") == null)
    val outside = requireNotNull(ManualCoordinateSelection.parse("0", "0"))
    check(outside.gcjLatitude == 0.0 && outside.gcjLongitude == 0.0)
    val inside = requireNotNull(ManualCoordinateSelection.parse("30", "100"))
    val once = CoordinateUtils.wgs84ToGcj02(30.0, 100.0)
    check(inside.gcjLatitude == once.lat && inside.gcjLongitude == once.lng)

    val main = MainViewModel()
    val form = ManualCoordinateViewModel()
    form.editLatitude("30"); form.editLongitude("100")
    check(form.applyTo(main::acceptManualWgs84))
    val picked = main._uiState.value
    check(picked.latitudeInput == once.lat.toString() && picked.longitudeInput == once.lng.toString())
    check(picked.mapConfirmedPoint == (once.lat to once.lng))
    check(picked.pinnedCollectedLocationId == null && main.pinnedLocationRecordId == null)
    check(picked.collectedWifiJson == "[]" && picked.collectedCellJson == "[]" && picked.collectedBluetoothJson == "[]")
    check(!picked.canMockWifi && !picked.canMockCell && !picked.canMockBluetooth)
    check(picked.wifiApCount == 0 && picked.wifiLoadStatus == WifiLoadStatus.IDLE)
    check(picked.selectedCollectionRouteId == 42L) // route draft/history are not discarded
    check(main.evaluations == 1 && main.liveUpdates == 0 && main.calls == 1)
    val undo = requireNotNull(picked.availableMapUndo)
    val restored = picked.undoMapPick(undo)
    check(restored.latitudeInput == "1" && restored.longitudeInput == "2")
    check(restored.pinnedCollectedLocationId == 1L && restored.mapConfirmedPoint == (1.0 to 2.0))

    for (busy in listOf(
        picked.copy(isInitializing = true),
        picked.copy(routeInProgress = true),
        picked.copy(fixedAction = FixedAction.STARTING),
        picked.copy(fixedAction = FixedAction.UNCONFIRMED),
        picked.copy(fixedAction = FixedAction.STOPPING),
        picked.copy(isContinuousScanning = true),
        picked.copy(isStoppingCollection = true),
    )) {
        main._uiState.value = busy
        form.editLatitude("20"); form.editLongitude("90")
        check(!form.applyTo(main::acceptManualWgs84))
        check(form.error == ManualCoordinateViewModel.Error.BUSY && main._uiState.value === busy)
    }
    val beforeInvalid = main._uiState.value
    val beforeCalls = main.calls
    form.editLatitude("bad")
    check(!form.applyTo(main::acceptManualWgs84))
    check(form.error == ManualCoordinateViewModel.Error.INVALID && main.calls == beforeCalls && main._uiState.value === beforeInvalid)

    val active = main._uiState.value.copy(isStoppingCollection = false, isSpoofingActive = true)
    main._uiState.value = active
    form.editLatitude("20"); form.editLongitude("90")
    check(form.applyTo(main::acceptManualWgs84))
    check(main.liveUpdates == 1 && main._uiState.value.mapUndo == null)

    val host = MainViewModel()
    var selected: ManualCoordinateSelection? = null
    ManualCoordinateForMainViewModel(host, enabled = false, onSelected = { selected = it })
    check(!requireNotNull(capturedSelection)(inside) && host.calls == 0 && selected == null)
    ManualCoordinateForMainViewModel(host, enabled = true, onSelected = { selected = it })
    check(requireNotNull(capturedSelection)(inside) && host.calls == 1 && selected === inside)
    val blocked = host._uiState.value.copy(isContinuousScanning = true)
    host._uiState.value = blocked
    selected = null
    check(!requireNotNull(capturedSelection)(outside) && selected == null && host._uiState.value === blocked)
    println("PASS: WGS conversion, guarded host bridge, actual selection reducer, undo and live-selection delegation")
}
