package com.vincenthzr.locationspoofer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vincenthzr.locationspoofer.data.repository.LocationRepository
import com.vincenthzr.locationspoofer.data.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * 仅允许持有 CONTROL_LOCATION 签名权限的同签名自动化客户端启停模拟定位：
 * - com.vincenthzr.locationspoofer.START（附带 int extra "favorite"：收藏列表里的索引，从 0 开始）
 * - com.vincenthzr.locationspoofer.STOP
 * 只能从用户自己已保存的收藏点里选一个启动，不接受外部传入的任意坐标。
 */
class SpoofingControlReceiver : BroadcastReceiver(), KoinComponent {
    private val locationRepository: LocationRepository by inject()
    private val settingsRepository: SettingsRepository by inject()

    companion object {
        const val ACTION_START = "com.vincenthzr.locationspoofer.START"
        const val ACTION_STOP = "com.vincenthzr.locationspoofer.STOP"
        const val EXTRA_FAVORITE = "favorite"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_START -> try {
                        handleStart(context, intent)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        android.util.Log.w("SpoofingControl", "Session start not confirmed")
                    }
                    ACTION_STOP -> handleStop(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleStart(context: Context, intent: Intent) {
        if (locationRepository.isStopPending) return
        val index = intent.getIntExtra(EXTRA_FAVORITE, -1)
        val loc = settingsRepository.getSavedLocations().getOrNull(index) ?: return

        val now = System.currentTimeMillis()
        locationRepository.startSpoofing(
            context, loc.lat, loc.lng,
            "STILL", 0f, now,
            emptyList(), false,
            settingsRepository.getAppCoordinateSystems(),
            loc.wifiJson, loc.cellJson, loc.bluetoothJson,
            settingsRepository.mockWifi, settingsRepository.mockCell, settingsRepository.mockBluetooth,
            settingsRepository.enableJitter
        )
        settingsRepository.isSpoofingActive = true
        settingsRepository.lastSpoofedLat = loc.lat.toString()
        settingsRepository.lastSpoofedLng = loc.lng.toString()
    }

    private suspend fun handleStop(context: Context) {
        try {
            locationRepository.stopSpoofing(context)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            android.util.Log.w("SpoofingControl", "Service stop not confirmed; pending retry")
        }
    }
}
