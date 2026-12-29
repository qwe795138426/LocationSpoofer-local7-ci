package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection
import com.vincenthzr.locationspoofer.maplessui.ManualCoordinateViewModel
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
    check(main._uiState.value.latitudeInput == once.lat.toString())
    check(main._uiState.value.longitudeInput == once.lng.toString())
    check(main._uiState.value.pinnedCollectedLocationId == null && main.pinnedLocationRecordId == null)
    check(main.evaluations == 1)
    val before = main._uiState.value.copy(canStartFixed = false)
    main._uiState.value = before
    form.editLatitude("20"); form.editLongitude("90")
    check(!form.applyTo(main::acceptManualWgs84))
    check(form.error == ManualCoordinateViewModel.Error.BUSY && main._uiState.value == before)
    form.editLatitude("bad")
    check(!form.applyTo(main::acceptManualWgs84))
    check(form.error == ManualCoordinateViewModel.Error.INVALID && main.evaluations == 1)
    println("PASS: synthetic datum conversion, validation, VM bridge and busy state")
}
