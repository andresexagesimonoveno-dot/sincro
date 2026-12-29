package com.sincro.launcher

import android.app.Application
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.os.UserHandle
import com.nexo.agent.NexoAgent
import com.nexo.agent.NexoModule
import com.sincro.launcher.module.ModuleRegistry

/**
 * Punto de inicializaciÃ³n comÃºn a todas las pantallas. Registrar aquÃ­ los mÃ³dulos:
 * ModuleRegistry.register(MiModulo())
 */
class SincroApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // La lista de apps se recarga solo cuando algo cambia, no en cada regreso.
        getSystemService(LauncherApps::class.java).registerCallback(object : LauncherApps.Callback() {
            override fun onPackageAdded(packageName: String, user: UserHandle) = AppRepository.invalidate()
            override fun onPackageRemoved(packageName: String, user: UserHandle) = AppRepository.invalidate()
            override fun onPackageChanged(packageName: String, user: UserHandle) = AppRepository.invalidate()
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
                AppRepository.invalidate()
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
                AppRepository.invalidate()
        })
        ModuleRegistry.register(NexoModule)
        NexoAgent.init(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppRepository.invalidate()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) IconCache.trim()
    }
}

