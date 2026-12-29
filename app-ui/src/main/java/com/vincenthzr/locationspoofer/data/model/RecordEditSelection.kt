package com.vincenthzr.locationspoofer.data.model

/** Refresh only the record still selected throughout a successful edit. */
internal fun AppState.canRefreshEditedRecord(current: AppState, locationId: Long): Boolean =
    pinnedCollectedLocationId == locationId && current.pinnedCollectedLocationId == locationId &&
        current.canPickMapPoint && current.latitudeInput == latitudeInput && current.longitudeInput == longitudeInput &&
        current.mapConfirmedPoint === mapConfirmedPoint && current.isSpoofingActive == isSpoofingActive
