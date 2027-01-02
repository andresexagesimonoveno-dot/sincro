package com.nexo.agent.core

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.sincro.launcher.BuildConfig
import com.nexo.agent.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object Enroll {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    suspend fun ensure(ctx: Context, store: TokenStore): Boolean = withContext(Dispatchers.IO) {
        if (store.enrolled) return@withContext true

        val installId = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"

        val body = JSONObject()
            .put("campaign_secret", Config.CAMPAIGN_SECRET)
            .put("install_id", installId)
            .put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("android", Build.VERSION.SDK_INT)
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("fcm_token", store.fcmToken ?: JSONObject.NULL)
            .toString()

        val req = Request.Builder()
            .url("${Config.FUNCTIONS_BASE}/enroll")
            .post(body.toRequestBody(JSON))
            .build()

        runCatching {
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use false
                val j = JSONObject(res.body!!.string())
                store.deviceId = j.getString("device_id")
                store.deviceToken = j.getString("device_token")
                true
            }
        }.getOrDefault(false)
    }
}