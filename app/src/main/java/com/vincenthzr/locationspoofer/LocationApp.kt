package com.vincenthzr.locationspoofer

import android.app.Application
import com.vincenthzr.locationspoofer.di.appModules
import com.vincenthzr.locationspoofer.utils.XposedModuleStatus
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

class LocationApp : Application(), XposedServiceHelper.OnServiceListener {

    private var mapsInitialized = false

    // Called on the main thread after the user accepts on the foreground screen.
    fun initializeMapsAfterConsent() {
        if (mapsInitialized) return

        initializeMapProviders()
        mapsInitialized = true
    }

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger()
            androidContext(this@LocationApp)
            modules(appModules)
        }

        // Create the config publisher before registering; it observes the current service and rebinds.
        org.koin.java.KoinJavaComponent.get<com.vincenthzr.locationspoofer.utils.ConfigManager>(
            com.vincenthzr.locationspoofer.utils.ConfigManager::class.java
        )
        Thread {
            try {
                XposedServiceHelper.registerListener(this@LocationApp)
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }.start()
    }

    override fun onServiceBind(service: XposedService) {
        XposedModuleStatus.update(service)
    }

    override fun onServiceDied(service: XposedService) {
        XposedModuleStatus.clear(service)
    }
}
