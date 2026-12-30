package com.vincenthzr.locationspoofer.data.model

enum class FixedAction { IDLE, STARTING, UNCONFIRMED, STOPPING }
enum class WifiLoadStatus { IDLE, LOADING, DONE }
enum class RoutePlanStage { IDLE, SELECTING, READY }

data class AppState(
    val isInitializing: Boolean = false,
    val routeInProgress: Boolean = false,
    val routePoints: List<RoutePoint> = emptyList(),
    val routePlanStage: RoutePlanStage = RoutePlanStage.SELECTING,
    val savedRoutes: List<SavedRoute> = emptyList(),
    val useRealRoute: Boolean = false,
    val roadPlan: Any? = null,
    val fixedAction: FixedAction = FixedAction.IDLE,
    val isContinuousScanning: Boolean = false,
    val isStoppingCollection: Boolean = false,
    val isRouteCollection: Boolean = false,
    val isDrawingCollectionRoute: Boolean = false,
    val collectionRoutePoints: List<RoutePoint> = emptyList(),
    val isSpoofingActive: Boolean = false,
    val latitudeInput: String = "1",
    val longitudeInput: String = "2",
    val selectedCollectionRouteId: Long? = 42,
    val pinnedCollectedLocationId: Long? = 1,
    val pinnedLocationName: String? = "fixture",
    val mapConfirmedPoint: Pair<Double, Double>? = 1.0 to 2.0,
    val mapUndo: MapUndo? = null,
    val showCoordinateError: Boolean = true,
    val collectedWifiJson: String = "old wifi",
    val collectedCellJson: String = "old cell",
    val collectedBluetoothJson: String = "old bluetooth",
    val canMockWifi: Boolean = true,
    val canMockCell: Boolean = true,
    val canMockBluetooth: Boolean = true,
    val wifiApCount: Int = 3,
    val savedLocations: List<SavedLocation> = emptyList(),
    val wifiLoadStatus: WifiLoadStatus = WifiLoadStatus.DONE,
)
