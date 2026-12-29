package com.vincenthzr.locationspoofer.viewmodel

import com.vincenthzr.locationspoofer.mapless.ManualCoordinateSelection

/** Reuse the host's guarded selection, environment reset, undo and live-update path. */
internal fun MainViewModel.acceptManualWgs84(selection: ManualCoordinateSelection): Boolean =
    confirmMapPoint(selection.gcjLatitude, selection.gcjLongitude)
