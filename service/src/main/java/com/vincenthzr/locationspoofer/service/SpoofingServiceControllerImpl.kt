package com.vincenthzr.locationspoofer.service

import android.content.Context
import android.content.Intent
import com.vincenthzr.locationspoofer.data.repository.SpoofingServiceController

class SpoofingServiceControllerImpl : SpoofingServiceController {
    override val lifecycle get() = SpoofingService.lifetime.snapshots
    override val isRunning: Boolean
        get() = SpoofingService.isRunning

    override suspend fun startForeground(context: Context, lat: Double, lng: Double) {
        SpoofingService.starts.await { id ->
            checkNotNull(context.startForegroundService(
                Intent(context, SpoofingService::class.java).apply {
                    action = SpoofingService.ACTION_START
                    putExtra(SpoofingService.EXTRA_REQUEST, id)
                    putExtra(SpoofingService.EXTRA_LAT, lat)
                    putExtra(SpoofingService.EXTRA_LNG, lng)
                }
            ))
        }
    }

    override suspend fun stop(context: Context) {
        SpoofingService.starts.invalidate()
        SpoofingService.lifetime.stop {
            context.stopService(Intent(context, SpoofingService::class.java))
        }
    }

    override val isFloatingJoystickShowing: Boolean
        get() = FloatingJoystickService.isShowing

    override fun setFloatingJoystickVisible(context: Context, visible: Boolean) {
        val intent = Intent(context, FloatingJoystickService::class.java)
        if (visible) context.startService(intent) else context.stopService(intent)
    }
}
