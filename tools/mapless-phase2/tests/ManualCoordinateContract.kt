package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.data.model.FixedAction
import com.vincenthzr.locationspoofer.data.model.WifiLoadStatus
import com.vincenthzr.locationspoofer.data.model.RoadPlanFailure
import com.vincenthzr.locationspoofer.data.model.RoutePoint
import com.vincenthzr.locationspoofer.data.model.availableMapUndo
import com.vincenthzr.locationspoofer.data.model.undoMapPick
import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection
import com.vincenthzr.locationspoofer.mapless.CoordinateSearch
import com.vincenthzr.locationspoofer.maplessui.ManualCoordinateViewModel
import com.vincenthzr.locationspoofer.maplessui.capturedSelection
import com.vincenthzr.locationspoofer.ui.components.mapless.ManualCoordinateForMainViewModel
import com.vincenthzr.locationspoofer.utils.CoordinateUtils
import android.content.Context
import kotlinx.coroutines.runBlocking

fun main() {
    check(ManualCoordinateSelection.parse("NaN", "0") == null)
    check(ManualCoordinateSelection.parse("90.000000000000000001", "0") == null)
    val outside = requireNotNull(ManualCoordinateSelection.parse("0", "0"))
    check(outside.gcjLatitude == 0.0 && outside.gcjLongitude == 0.0)
    val inside = requireNotNull(ManualCoordinateSelection.parse("30", "100"))
    val once = CoordinateUtils.wgs84ToGcj02(30.0, 100.0)
    check(inside.gcjLatitude == once.lat && inside.gcjLongitude == once.lng)
    check(convertNativeToUi(Context(), 30.0, 100.0) == (once.lat to once.lng))
    val nativeHost = MainViewModel()
    var nativeResult: Pair<Double, Double>? = null
    nativeHost.fetchCurrentLocation(Context()) { lat, lng -> nativeResult = lat to lng }
    check(nativeHost.nativeCallbackRequests == 1 && nativeResult == (10.0 to 20.0))
    check(runBlocking { nativeHost.fetchRealLocationSilent(Context()) } == (10.0 to 20.0))
    check(nativeHost.nativeSilentRequests == 1)
    check(runBlocking { nativeHost.fetchRoadPoints(listOf(RoutePoint(1.0, 2.0), RoutePoint(3.0, 4.0))) } == null)
    check(classifyRoadFailure(IllegalStateException()) == RoadPlanFailure.REQUEST)
    val collection = MainViewModel()
    check(collection.addCollectionRoutePoint(0.0, 0.0) == CollectionPointResult.BUSY)
    collection._uiState.value = collection._uiState.value.copy(isRouteCollection = true, isDrawingCollectionRoute = true)
    check(collection.addCollectionRoutePoint(Double.NaN, 0.0) == CollectionPointResult.INVALID)
    check(collection.addCollectionRoutePoint(0.0, 0.0) == CollectionPointResult.ADDED)
    check(collection.addCollectionRoutePoint(0.0, 0.000001) == CollectionPointResult.TOO_CLOSE)
    check(collection.addCollectionRoutePoint(0.0, 0.0001) == CollectionPointResult.ADDED)
    check(collection._uiState.value.collectionRoutePoints.size == 2)
    val drawing = collection._uiState.value
    collection._uiState.value = drawing.copy(isContinuousScanning = true)
    check(collection.addCollectionRoutePoint(1.0, 1.0) == CollectionPointResult.BUSY)
    check(collection._uiState.value.collectionRoutePoints == drawing.collectionRoutePoints)
    collection._uiState.value = drawing.copy(isDrawingCollectionRoute = false)
    check(collection.addCollectionRoutePoint(1.0, 1.0) == CollectionPointResult.BUSY)
    val query = requireNotNull(CoordinateSearch.parse(" 30 , 100 "))
    check(query.gcjLatitude == once.lat && query.gcjLongitude == once.lng)
    for (invalid in listOf("", "30", "30,100,1", "NaN,0", "91,0", ",0", "0,181")) {
        check(CoordinateSearch.parse(invalid) == null)
    }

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

    // Exercise the real save and restore functions against an in-memory repository.
    val saveHost = MainViewModel()
    saveHost._uiState.value = saveHost._uiState.value.copy(
        latitudeInput = once.lat.toString(), longitudeInput = once.lng.toString(),
        collectedWifiJson = "{\"nearbyWifi\":[{},{}],\"isConnected\":true,\"connectedWifi\":{}}",
        collectedCellJson = "[\"synthetic-cell\"]", collectedBluetoothJson = "[\"synthetic-bt\"]"
    )
    check(!saveHost.saveCurrentLocation("stale", "1" to "2"))
    check(saveHost.settingsRepository.getSavedLocations().isEmpty())
    val selectedCoordinates = saveHost._uiState.value.let { it.latitudeInput to it.longitudeInput }
    check(saveHost.saveCurrentLocation("synthetic", selectedCoordinates))
    val saved = saveHost.settingsRepository.getSavedLocations().single()
    check(saved.lat == once.lat && saved.lng == once.lng && saved.name == "synthetic")
    saveHost._uiState.value = saveHost._uiState.value.copy(latitudeInput = "0", longitudeInput = "0", collectedWifiJson = "[]", collectedCellJson = "[]", collectedBluetoothJson = "[]")
    saveHost.loadSavedLocation(saved)
    val restoredSaved = saveHost._uiState.value
    check(restoredSaved.latitudeInput == once.lat.toString() && restoredSaved.longitudeInput == once.lng.toString())
    check(restoredSaved.collectedWifiJson == saved.wifiJson && restoredSaved.collectedCellJson == saved.cellJson && restoredSaved.collectedBluetoothJson == saved.bluetoothJson)
    check(restoredSaved.wifiApCount == 3 && restoredSaved.wifiLoadStatus == WifiLoadStatus.DONE)
    check(saveHost.parseWifiCount("[{},{},{}]") == 3 && saveHost.parseWifiCount("bad") == 0)
    saveHost._uiState.value = restoredSaved.copy(latitudeInput = "NaN")
    check(!saveHost.saveCurrentLocation("invalid", "NaN" to restoredSaved.longitudeInput))
    check(saveHost.settingsRepository.getSavedLocations().size == 1)
    println("PASS: coordinate search, actual save/restore methods with fake repository, guarded selection and undo")
}
