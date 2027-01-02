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
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class Reporter(private val store: TokenStore) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    fun post(
        path: String,
        body: String,
        connectTimeoutS: Long = 15,
        readTimeoutS: Long = 35,
        writeTimeoutS: Long = 30,
        callTimeoutS: Long = (readTimeoutS + 10).coerceAtLeast(15),
    ): JSONObject? {
        val token = store.deviceToken ?: return null
        val req = Request.Builder()
            .url("${Config.FUNCTIONS_BASE}/$path")
            .header("x-device-token", token)
            .post(body.toRequestBody(JSON))
            .build()
        return executeJson(req, connectTimeoutS, readTimeoutS, writeTimeoutS, callTimeoutS)
    }

    private fun executeJson(
        request: Request,
        connectTimeoutS: Long,
        readTimeoutS: Long,
        writeTimeoutS: Long,
        callTimeoutS: Long,
    ): JSONObject? {
        val client = http.newBuilder()
            .connectTimeout(connectTimeoutS.coerceAtLeast(1), TimeUnit.SECONDS)
            .readTimeout(readTimeoutS.coerceAtLeast(1), TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutS.coerceAtLeast(1), TimeUnit.SECONDS)
            .callTimeout(callTimeoutS.coerceAtLeast(1), TimeUnit.SECONDS)
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) JSONObject() else JSONObject(raw)
            }
        }.getOrNull()
    }

    /** Same command ID always maps to the same private Storage object name. */
    suspend fun uploadCapture(commandId: String, png: ByteArray, w: Int, h: Int): JSONObject? =
        withContext(Dispatchers.IO) {
            val name = captureObjectName(commandId)
            val url = post(
                "upload-url",
                JSONObject().put("name", name).toString(),
                readTimeoutS = 20,
                callTimeoutS = 30,
            ) ?: return@withContext null

            val uploadUrl = url.optString("upload_url")
            if (uploadUrl.isBlank()) return@withContext null
            val put = Request.Builder()
                .url(uploadUrl)
                .put(png.toRequestBody("image/png".toMediaType()))
                .build()

            val uploadClient = http.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(45, TimeUnit.SECONDS)
                .callTimeout(90, TimeUnit.SECONDS)
                .build()
            val ok = runCatching {
                uploadClient.newCall(put).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (!ok) return@withContext null

            val digest = MessageDigest.getInstance("SHA-256")
                .digest(png).joinToString("") { "%02x".format(it) }
            val path = url.optString("path")
            if (path.isBlank()) return@withContext null
            JSONObject()
                .put("path", path)
                .put("object_name", name)
                .put("width", w).put("height", h)
                .put("bytes", png.size).put("sha256", digest)
        }

    fun postNetEvents(events: List<JSONObject>): Boolean {
        if (events.isEmpty()) return true
        return post(
            "net-ingest",
            JSONObject().put("events", JSONArray(events)).toString(),
            readTimeoutS = 20,
            callTimeoutS = 30,
        ) != null
    }

    companion object {
        fun captureObjectName(commandId: String): String {
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(commandId.toByteArray(Charsets.UTF_8))
                .take(16)
                .joinToString("") { "%02x".format(it) }
            return "capture-$hash.png"
        }
    }
}
