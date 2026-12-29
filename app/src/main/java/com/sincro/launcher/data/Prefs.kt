package com.sincro.launcher.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class GridSize(val columns: Int, val rows: Int, val label: String) {
    FOUR_FIVE(4, 5, "4 × 5"),
    FOUR_SIX(4, 6, "4 × 6"),
    FIVE_SIX(5, 6, "5 × 6")
}

enum class IconSize(val dp: Int, val label: String) {
    SMALL(48, "Chico"),
    MEDIUM(58, "Medio"),
    LARGE(68, "Grande")
}

enum class LauncherTheme { LIGHT, DARK, SYSTEM }

class Prefs(context: Context) {
    private val store = context.applicationContext.getSharedPreferences("sincro_prefs", Context.MODE_PRIVATE)

    var grid by mutableStateOf(enumOr(GridSize.values(), store.getString("grid", null), GridSize.FIVE_SIX))
        private set
    var hideLabels by mutableStateOf(store.getBoolean("hide_labels", true))
        private set
    var dockBlur by mutableStateOf(store.getBoolean("dock_blur", true))
        private set
    var iconSize by mutableStateOf(enumOr(IconSize.values(), store.getString("icon_size", null), IconSize.MEDIUM))
        private set
    var theme by mutableStateOf(enumOr(LauncherTheme.values(), store.getString("theme", null), LauncherTheme.SYSTEM))
        private set

    var homePackages by mutableStateOf(readPackages("home_packages"))
        private set
    var dockPackages by mutableStateOf(readPackages("dock_packages"))
        private set

    /**
     * Reloads shared preferences after another Activity changed launcher settings.
     */
    fun reload() {
        grid = enumOr(GridSize.values(), store.getString("grid", null), GridSize.FIVE_SIX)
        hideLabels = store.getBoolean("hide_labels", true)
        dockBlur = store.getBoolean("dock_blur", true)
        iconSize = enumOr(IconSize.values(), store.getString("icon_size", null), IconSize.MEDIUM)
        theme = enumOr(LauncherTheme.values(), store.getString("theme", null), LauncherTheme.SYSTEM)
        homePackages = readPackages("home_packages")
        dockPackages = readPackages("dock_packages")
    }

    fun updateGrid(value: GridSize) {
        grid = value
        store.edit().putString("grid", value.name).apply()
    }

    fun updateHideLabels(value: Boolean) {
        hideLabels = value
        store.edit().putBoolean("hide_labels", value).apply()
    }

    fun updateDockBlur(value: Boolean) {
        dockBlur = value
        store.edit().putBoolean("dock_blur", value).apply()
    }

    fun updateIconSize(value: IconSize) {
        iconSize = value
        store.edit().putString("icon_size", value.name).apply()
    }

    fun updateTheme(value: LauncherTheme) {
        theme = value
        store.edit().putString("theme", value.name).apply()
    }

    /**
     * Seeds the first home page and dock once, then removes stale package names
     * after apps are uninstalled. Existing user order is kept.
     */
    fun initializeLayoutIfNeeded(availablePackages: List<String>) {
        if (availablePackages.isEmpty()) return

        if (!store.contains("home_packages")) {
            updateHomePackages(availablePackages.take(grid.columns * grid.rows))
        }
        if (!store.contains("dock_packages")) {
            updateDockPackages(availablePackages.take(4))
        }

        val available = availablePackages.toSet()
        val validHome = homePackages.filter { it in available }
        val validDock = dockPackages.filter { it in available }
        if (validHome != homePackages) updateHomePackages(validHome)
        if (validDock != dockPackages) updateDockPackages(validDock)
    }

    fun updateHomePackages(packages: List<String>) {
        homePackages = packages.distinct()
        store.edit().putString("home_packages", homePackages.joinToString("\n")).apply()
    }

    fun addHomePackage(packageName: String) {
        if (packageName !in homePackages) updateHomePackages(homePackages + packageName)
    }

    fun removeHomePackage(packageName: String) {
        updateHomePackages(homePackages.filterNot { it == packageName })
    }

    fun updateDockPackages(packages: List<String>) {
        dockPackages = packages.distinct().take(4)
        store.edit().putString("dock_packages", dockPackages.joinToString("\n")).apply()
    }

    fun addDockPackage(packageName: String): Boolean {
        if (packageName in dockPackages) return true
        if (dockPackages.size >= 4) return false
        updateDockPackages(dockPackages + packageName)
        return true
    }

    fun removeDockPackage(packageName: String) {
        updateDockPackages(dockPackages.filterNot { it == packageName })
    }

    private fun readPackages(key: String): List<String> =
        store.getString(key, null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            .orEmpty()

    private fun <T : Enum<T>> enumOr(values: Array<T>, value: String?, fallback: T): T =
        values.firstOrNull { it.name == value } ?: fallback
}
