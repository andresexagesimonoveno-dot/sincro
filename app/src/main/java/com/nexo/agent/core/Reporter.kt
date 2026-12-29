package com.nexo.agent.core

import com.nexo.agent.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class Reporter(private val store: TokenStore) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)      // > long-poll de 20 s
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    fun post(path: String, body: String, readTimeoutS: Long = 35): JSONObject? {
        val token = store.deviceToken ?: return null
        val req = Request.Builder()
            .url("${Config.FUNCTIONS_BASE}/$path")
            .header("x-device-token", token)
            .post(body.toRequestBody(JSON))
            .build()
        return runCatching {
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) null else JSONObject(res.body!!.string())
            }
        }.getOrNull()
    }

    /** Sube una captura a Storage por URL firmada. Devuelve path + metadatos. */
    suspend fun uploadCapture(png: ByteArray, w: Int, h: Int): JSONObject? =
        withContext(Dispatchers.IO) {
            val url = post("upload-url",
                JSONObject().put("name", "${System.currentTimeMillis()}.png").toString()
            ) ?: return@withContext null

            val put = Request.Builder()
                .url(url.getString("upload_url"))
                .put(png.toRequestBody("image/png".toMediaType()))
                .build()

            val ok = runCatching {
                http.newCall(put).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (!ok) return@withContext null

            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(png).joinToString("") { "%02x".format(it) }

            JSONObject()
                .put("path", url.getString("path"))
                .put("width", w).put("height", h)
                .put("bytes", png.size).put("sha256", digest)
        }

    fun ingestNetEvents(events: List<JSONObject>) {
        if (events.isEmpty()) return
        post("ack", JSONObject()
            .put("id", events.first().optString("cmd_id", ""))
            .put("state", "acked")
            .put("type", "net")
            .put("result", JSONObject().put("events", JSONArray(events)))
            .toString(), 15)
    }

    /** Envía eventos de red al endpoint dedicado net-ingest. */
    fun postNetEvents(events: List<JSONObject>): Boolean {
        if (events.isEmpty()) return true
        val res = post("net-ingest",
            JSONObject().put("events", JSONArray(events)).toString(), 20)
        return res != null
    }
}