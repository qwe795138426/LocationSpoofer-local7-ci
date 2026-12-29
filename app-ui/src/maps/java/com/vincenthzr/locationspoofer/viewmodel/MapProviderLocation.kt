package com.vincenthzr.locationspoofer.viewmodel

import android.content.Context
import java.util.Locale
import androidx.lifecycle.viewModelScope
import com.amap.api.location.AMapLocationClient
import com.amap.api.location.AMapLocationClientOption
import com.vincenthzr.locationspoofer.ui.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

// 当前位置获取
internal fun MainViewModel.fetchCurrentLocation(ctx: Context, forceCallback: ((Double, Double) -> Unit)? = null) {
    viewModelScope.launch(Dispatchers.Main) {
        val client = try {
            AMapLocationClient(ctx.applicationContext)
        } catch (e: Exception) {
            fallbackToNativeLocation(ctx, forceCallback, true)
            return@launch
        }
        client.setLocationOption(AMapLocationClientOption().apply {
            locationMode = AMapLocationClientOption.AMapLocationMode.Hight_Accuracy
            isOnceLocation = true
            isNeedAddress = false // 禁用逆地理编码，防止因未开通Web服务导致 SERVICE_NOT_EXIST 鉴权错误
        })
        client.setLocationListener { loc ->
            if (loc != null && loc.errorCode == 0) {
                if (forceCallback != null) {
                    forceCallback(loc.latitude, loc.longitude)
                } else if (_uiState.value.longitudeInput.isEmpty() || _uiState.value.latitudeInput.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            latitudeInput = String.format("%.6f", loc.latitude),
                            longitudeInput = String.format("%.6f", loc.longitude),
                            showCoordinateError = false
                        )
                    }
                }
            } else {
                // 如果鉴权失败(如 SERVICE_NOT_EXIST)或其他错误，回退到原生定位
                fallbackToNativeLocation(ctx, forceCallback, true)
            }
            client.stopLocation()
            client.onDestroy()
        }
        client.startLocation()
    }
}


internal suspend fun MainViewModel.fetchRealLocationSilent(ctx: Context): Pair<Double, Double>? {
    val amapResult = withTimeoutOrNull(15_000) {
        suspendCancellableCoroutine<Pair<Double, Double>?> { cont ->
            val client = try {
                AMapLocationClient(ctx.applicationContext)
            } catch (error: Exception) {
                cont.resume(null)
                return@suspendCancellableCoroutine
            }
            fun closeClient() {
                runCatching { client.stopLocation(); client.onDestroy() }
            }
            cont.invokeOnCancellation { closeClient() }
            client.setLocationOption(AMapLocationClientOption().apply {
                locationMode = AMapLocationClientOption.AMapLocationMode.Hight_Accuracy
                isOnceLocation = true
                isNeedAddress = false
            })
            client.setLocationListener { location ->
                closeClient()
                if (cont.isActive) {
                    cont.resume(if (location != null && location.errorCode == 0) {
                        location.latitude to location.longitude
                    } else null)
                }
            }
            if (cont.isActive) client.startLocation() else closeClient()
        }
    }
    return amapResult ?: fallbackToNativeLocationSilent(ctx, true)
}


internal fun convertNativeToUi(ctx: Context, lat: Double, lng: Double): Pair<Double, Double> {
    val converter = com.amap.api.maps.CoordinateConverter(ctx).apply {
        from(com.amap.api.maps.CoordinateConverter.CoordType.GPS)
        coord(com.amap.api.maps.model.LatLng(lat, lng))
    }
    val result = converter.convert()
    return result.latitude to result.longitude
}
