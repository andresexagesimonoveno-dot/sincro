package com.sincro.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(
    val label: String,
    val packageName: String,
    val activityName: String,
    val updatedAt: Long
) {
    val iconKey: String get() = "$packageName/$activityName:$updatedAt"
}

/** Consulta las apps lanzables. No retiene iconos: de eso se encarga [IconCache]. */
object AppRepository {
    /** Cambia solo cuando cambian los paquetes o la configuración. */
    var version by mutableIntStateOf(0)
        private set
    var cached: List<AppEntry> = emptyList()
        private set

    fun invalidate() { version++ }

    /** Lectura pesada: llamar siempre fuera del hilo principal. */
    fun load(context: Context): List<AppEntry> {
        val packageManager = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                val packageName = info.activityInfo.packageName
                AppEntry(
                    label = runCatching { info.loadLabel(packageManager).toString() }
                        .getOrDefault(packageName),
                    packageName = packageName,
                    activityName = info.activityInfo.name,
                    updatedAt = runCatching {
                        packageManager.getPackageInfo(packageName, 0).lastUpdateTime
                    }.getOrDefault(0L)
                )
            }
            .sortedBy { it.label.lowercase() }
            .also { cached = it }
    }
}

/** Iconos decodificados en una caché LRU con tope de memoria. */
object IconCache {
    private const val MAX_KB = 16 * 1024

    private val cache = object : LruCache<String, ImageBitmap>(MAX_KB) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4 / 1024
    }

    fun trim() = cache.trimToSize(MAX_KB / 2)

    fun peek(app: AppEntry): ImageBitmap? = cache.get(app.iconKey)

    /** Decodifica el icono: llamar fuera del hilo principal. */
    fun load(context: Context, app: AppEntry): ImageBitmap? = peek(app) ?: runCatching {
        val component = ComponentName(app.packageName, app.activityName)
        val pixels = (68 * context.resources.displayMetrics.density).toInt().coerceAtMost(192)
        render(context.packageManager.getActivityIcon(component), pixels).asImageBitmap()
    }.getOrNull()?.also { cache.put(app.iconKey, it) }

    /**
     * Los iconos adaptativos se dibujan sin la máscara del fabricante, para que
     * el squircle del launcher sea la única forma visible.
     */
    private fun render(drawable: Drawable, pixels: Int): Bitmap {
        if (drawable !is AdaptiveIconDrawable) return drawable.toBitmap(pixels, pixels)
        val bitmap = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Las capas miden 108 dp y la zona visible 72 dp: sobra un 25 % por lado.
        val extra = pixels / 4
        listOfNotNull(drawable.background, drawable.foreground).forEach { layer ->
            layer.setBounds(-extra, -extra, pixels + extra, pixels + extra)
            layer.draw(canvas)
        }
        return bitmap
    }
}
