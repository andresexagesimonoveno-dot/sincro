package com.nexo.agent.agent

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.ServiceCompat
import java.io.ByteArrayOutputStream

/**
 * Captura con MediaProjection. Un solo VirtualDisplay + ImageReader por sesión.
 * Mutex de un hilo y close() en finally: evita la "segunda captura nula".
 *
 * Android 14: la FGS de tipo mediaProjection debe estar viva ANTES de
 * createVirtualDisplay, o tira SecurityException.
 */
class CaptureService : Service() {

    companion object {
        @Volatile var instance: CaptureService? = null
        private const val CH = "nexo_cap"
        private const val TAG = "CaptureService"
    }

    private var projection: MediaProjection? = null
    private var vd: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var w = 720
    private var h = 1280
    private val lock = Any()

    @Volatile var needsConsent = true
        private set
    @Volatile var lastWidth = 0
        private set
    @Volatile var lastHeight = 0
        private set
    private var projCallback: MediaProjection.Callback? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getIntExtra("code", -1) ?: -1
        val data = intent?.getParcelableExtra<Intent>("data")
        // A restarted service must never reuse or invent a MediaProjection grant.
        if (code != Activity.RESULT_OK || data == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // Android 14 requires the mediaProjection foreground service before projection APIs.
        startForegroundCompat()
        try {
            if (projection == null) startProjection(code, data)
        } catch (error: SecurityException) {
            Log.w(TAG, "MediaProjection grant is no longer valid", error)
            needsConsent = true
        } catch (error: RuntimeException) {
            Log.e(TAG, "Unable to start MediaProjection", error)
            needsConsent = true
        }
        if (needsConsent) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this, 1, notification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(1, notification())
        }
    }

    private fun startProjection(code: Int, data: Intent) {
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mgr.getMediaProjection(code, data)

        // Callback registrado ANTES de createVirtualDisplay
        val cb = object : MediaProjection.Callback() {
            override fun onStop() {
                Log.w(TAG, "MediaProjection detenido por el sistema")
                synchronized(lock) {
                    runCatching { vd?.release() }
                    runCatching { reader?.close() }
                    vd = null
                    reader = null
                    projection = null
                    projCallback = null
                    needsConsent = true
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        projCallback = cb
        projection?.registerCallback(cb, Handler(Looper.getMainLooper()))

        val dm = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        w = dm.widthPixels; h = dm.heightPixels
        lastWidth = w; lastHeight = h

        synchronized(lock) {
            reader = ImageReader.newInstance(w, h, android.graphics.PixelFormat.RGBA_8888, 2)
            vd = projection?.createVirtualDisplay(
                "nexo", w, h, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader?.surface, null, null,
            )
            needsConsent = reader == null || vd == null
            if (needsConsent) {
                runCatching { projCallback?.let { projection?.unregisterCallback(it) } }
                runCatching { vd?.release() }
                runCatching { reader?.close() }
                runCatching { projection?.stop() }
                vd = null
                reader = null
                projection = null
                projCallback = null
            }
        }
    }

    fun isArmed(): Boolean = synchronized(lock) { reader != null && !needsConsent }

    /** Devuelve PNG o null. Serializado por lock: nunca dos capturas a la vez. */
    fun grab(): ByteArray? = synchronized(lock) {
        if (!isArmed()) return null
        val r = reader ?: return null
        var img: android.media.Image? = null
        try {
            img = r.acquireLatestImage() ?: return null
            val plane = img.planes[0]
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val paddedWidth = ImageMath.paddedWidth(w, pixelStride, rowStride)
            val padded = Bitmap.createBitmap(
                paddedWidth, h, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(plane.buffer)
            val bmp = if (!ImageMath.hasPadding(w, pixelStride, rowStride)) padded
                      else Bitmap.createBitmap(padded, 0, 0, w, h)
            try {
                val bos = ByteArrayOutputStream()
                if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)) {
                    Log.w(TAG, "PNG compression failed")
                    return null
                }
                bos.toByteArray()
            } finally {
                if (bmp !== padded) bmp.recycle()
                padded.recycle()
            }
        } catch (e: Exception) {
            Log.w(TAG, "grab fallo", e)
            null
        } finally {
            runCatching { img?.close() }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH, "Captura", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun notification(): Notification =
        Notification.Builder(this, CH)
            .setContentTitle("Sincro")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        synchronized(lock) {
            runCatching { projCallback?.let { projection?.unregisterCallback(it) } }
            runCatching { vd?.release() }
            runCatching { reader?.close() }
            runCatching { projection?.stop() }
            vd = null
            reader = null
            projection = null
            projCallback = null
            needsConsent = true
        }
        instance = null
        super.onDestroy()
    }
}
