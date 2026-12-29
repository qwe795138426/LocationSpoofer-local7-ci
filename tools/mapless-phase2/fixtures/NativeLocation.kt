package com.vincenthzr.locationspoofer.viewmodel

import android.content.Context

/** Stand-ins for the Android LocationManager paths; they never query a device. */
internal fun MainViewModel.fallbackToNativeLocation(ctx: Context, callback: ((Double, Double) -> Unit)?, convertToGcj: Boolean) {
    nativeCallbackRequests++
    check(convertToGcj)
    callback?.invoke(10.0, 20.0)
}
internal suspend fun MainViewModel.fallbackToNativeLocationSilent(ctx: Context, convertToGcj: Boolean): Pair<Double, Double>? {
    nativeSilentRequests++
    check(convertToGcj)
    return 10.0 to 20.0
}
