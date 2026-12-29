package com.sincro.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.concurrent.ConcurrentHashMap

data class AppEntry(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap?
)

/** Consulta las apps lanzables y reutiliza los iconos ya decodificados. */
object AppRepository {
    private const val ICON_PX = 192
    private val icons = ConcurrentHashMap<String, Pair<Long, ImageBitmap>>()

    /** Lectura pesada: llamar siempre fuera del hilo principal. */
    fun load(context: Context): List<AppEntry> {
        val packageManager = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                val packageName = info.activityInfo.packageName
                val updated = runCatching {
                    packageManager.getPackageInfo(packageName, 0).lastUpdateTime
                }.getOrDefault(0L)
                val cached = icons[packageName]?.takeIf { it.first == updated }?.second
                val icon = cached ?: runCatching {
                    info.loadIcon(packageManager).toBitmap(ICON_PX, ICON_PX).asImageBitmap()
                }.getOrNull()?.also { icons[packageName] = updated to it }
                AppEntry(
                    label = runCatching { info.loadLabel(packageManager).toString() }
                        .getOrDefault(packageName),
                    packageName = packageName,
                    icon = icon
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
