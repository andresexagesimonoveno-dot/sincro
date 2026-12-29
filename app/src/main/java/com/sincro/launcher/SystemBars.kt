package com.sincro.launcher

import android.app.Activity
import android.graphics.Color as AndroidColor
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Lets the launcher wallpaper extend behind the system bars while keeping
 * status/navigation symbols readable in both light and dark themes.
 */
fun configureSystemBars(activity: Activity, darkTheme: Boolean) {
    val window = activity.window
    window.statusBarColor = AndroidColor.TRANSPARENT
    window.navigationBarColor = AndroidColor.TRANSPARENT
    WindowCompat.setDecorFitsSystemWindows(window, false)

    WindowInsetsControllerCompat(window, window.decorView).apply {
        isAppearanceLightStatusBars = !darkTheme
        isAppearanceLightNavigationBars = !darkTheme
    }
}
