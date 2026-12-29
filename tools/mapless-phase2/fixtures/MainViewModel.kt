package com.vincenthzr.locationspoofer.viewmodel
import kotlinx.coroutines.flow.MutableStateFlow

data class FixtureState(
    val canStartFixed: Boolean = true,
    val isContinuousScanning: Boolean = false,
    val isStoppingCollection: Boolean = false,
    val latitudeInput: String = "",
    val longitudeInput: String = "",
    val selectedCollectionRouteId: Long? = 1,
    val pinnedCollectedLocationId: Long? = 1,
    val pinnedLocationName: String? = "fixture",
    val mapUndo: String? = "fixture",
    val showCoordinateError: Boolean = true,
)
class MainViewModel {
    val _uiState = MutableStateFlow(FixtureState())
    var pinnedLocationRecordId: Long? = 1
    var evaluations = 0
}
fun MainViewModel.evaluateMockCapabilities() { evaluations++ }
