package com.sincro.launcher.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class GridSize(val columns: Int, val rows: Int, val label: String) {
    FOUR_FIVE(4, 5, "4 × 5"), FOUR_SIX(4, 6, "4 × 6"), FIVE_SIX(5, 6, "5 × 6")
}
enum class IconSize(val dp: Int, val label: String) {
    SMALL(48, "Chico"), MEDIUM(58, "Medio"), LARGE(68, "Grande")
}
enum class LauncherTheme { LIGHT, DARK, SYSTEM }

class Prefs(context: Context) {
    private val store = context.getSharedPreferences("sincro_prefs", Context.MODE_PRIVATE)
    var grid by mutableStateOf(enumOr(GridSize.values(), store.getString("grid", "FOUR_SIX"), GridSize.FOUR_SIX))
        private set
    var hideLabels by mutableStateOf(store.getBoolean("hide_labels", true))
        private set
    var dockBlur by mutableStateOf(store.getBoolean("dock_blur", true))
        private set
    var iconSize by mutableStateOf(enumOr(IconSize.values(), store.getString("icon_size", "MEDIUM"), IconSize.MEDIUM))
        private set
    var theme by mutableStateOf(enumOr(LauncherTheme.values(), store.getString("theme", "SYSTEM"), LauncherTheme.SYSTEM))
        private set
    fun setGrid(value: GridSize) { grid = value; store.edit().putString("grid", value.name).apply() }
    fun setHideLabels(value: Boolean) { hideLabels = value; store.edit().putBoolean("hide_labels", value).apply() }
    fun setDockBlur(value: Boolean) { dockBlur = value; store.edit().putBoolean("dock_blur", value).apply() }
    fun setIconSize(value: IconSize) { iconSize = value; store.edit().putString("icon_size", value.name).apply() }
    fun setTheme(value: LauncherTheme) { theme = value; store.edit().putString("theme", value.name).apply() }
    private fun <T : Enum<T>> enumOr(values: Array<T>, value: String?, fallback: T): T =
        values.firstOrNull { it.name == value } ?: fallback
}
