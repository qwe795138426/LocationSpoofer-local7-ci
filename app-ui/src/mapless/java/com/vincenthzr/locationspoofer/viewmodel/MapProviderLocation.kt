package com.vincenthzr.locationspoofer.viewmodel

import android.content.Context
import com.vincenthzr.locationspoofer.utils.CoordinateUtils

/** Native Android location is used only through the existing permission-aware host path. */
internal fun MainViewModel.fetchCurrentLocation(ctx: Context, forceCallback: ((Double, Double) -> Unit)? = null) {
    fallbackToNativeLocation(ctx, forceCallback, true)
}

internal suspend fun MainViewModel.fetchRealLocationSilent(ctx: Context): Pair<Double, Double>? =
    fallbackToNativeLocationSilent(ctx, true)

internal fun convertNativeToUi(ctx: Context, lat: Double, lng: Double): Pair<Double, Double> {
    val result = CoordinateUtils.wgs84ToGcj02(lat, lng)
    return result.lat to result.lng
}
