package com.sincro.launcher.module

import android.content.Context
import android.content.Intent

interface LauncherModule {
    val id: String
    val title: String
    val description: String
    val order: Int
    fun status(context: Context): String?
    fun openIntent(context: Context): Intent?
}

object ModuleRegistry {
    private val modules = linkedMapOf<String, LauncherModule>()
    @Synchronized fun register(module: LauncherModule) { modules[module.id] = module }
    @Synchronized fun list(): List<LauncherModule> = modules.values.sortedBy { it.order }
}
