package com.vincenthzr.locationspoofer.data.model

/** One in-memory undo, never serialized. Do not retain AppState or environment payloads. */
class MapUndo internal constructor(
    internal val lat: String,
    internal val lng: String,
    internal val previous: Pair<Double, Double>?,
    internal val pin: Long?,
    internal val label: String?,
    internal val selected: Pair<Double, Double>
)

internal val AppState.canPickMapPoint get() = !isInitializing && !routeInProgress &&
    fixedAction == FixedAction.IDLE && !isContinuousScanning && !isStoppingCollection

internal fun validMapPoint(lat: Double?, lng: Double?) =
    lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0

/** Camera finish is not a user confirmation. Drag editing is opt-in and draft-only. */
internal fun AppState.acceptsDragPick(unlocked: Boolean): Boolean =
    unlocked && canPickMapPoint && !isSpoofingActive

internal fun AppState.pickMapPoint(
    lat: Double, lng: Double, pin: Long? = null, label: String? = null
): AppState {
    if (!canPickMapPoint || !validMapPoint(lat, lng)) return this
    if (latitudeInput.toDoubleOrNull() == lat && longitudeInput.toDoubleOrNull() == lng &&
        pinnedCollectedLocationId == pin && pinnedLocationName == label) return this
    val point = lat to lng
    return copy(
        latitudeInput = lat.toString(), longitudeInput = lng.toString(),
        mapConfirmedPoint = point, showCoordinateError = false,
        pinnedCollectedLocationId = pin, pinnedLocationName = label,
        mapUndo = if (isSpoofingActive) null else MapUndo(
            latitudeInput, longitudeInput, mapConfirmedPoint, pinnedCollectedLocationId, pinnedLocationName, point
        ),
        // A new point must not be saved with the last point's environment while lookup is pending.
        collectedWifiJson = "[]", collectedCellJson = "[]", collectedBluetoothJson = "[]",
        canMockWifi = false, canMockCell = false, canMockBluetooth = false,
        wifiApCount = 0, wifiLoadStatus = WifiLoadStatus.IDLE
    )
}

internal val AppState.availableMapUndo: MapUndo? get() = mapUndo?.takeIf {
    canPickMapPoint && !isSpoofingActive && mapConfirmedPoint === it.selected &&
        latitudeInput == it.selected.first.toString() && longitudeInput == it.selected.second.toString()
}

internal fun AppState.undoMapPick(token: MapUndo): AppState {
    if (availableMapUndo !== token) return this
    return copy(
        latitudeInput = token.lat, longitudeInput = token.lng, mapConfirmedPoint = token.previous,
        pinnedCollectedLocationId = token.pin, pinnedLocationName = token.label, mapUndo = null,
        collectedWifiJson = "[]", collectedCellJson = "[]", collectedBluetoothJson = "[]",
        canMockWifi = false, canMockCell = false, canMockBluetooth = false,
        wifiApCount = 0, wifiLoadStatus = WifiLoadStatus.IDLE
    )
}
