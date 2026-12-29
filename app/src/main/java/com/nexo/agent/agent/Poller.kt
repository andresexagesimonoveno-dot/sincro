package com.nexo.agent.agent

import com.nexo.agent.Config
import com.nexo.agent.core.NetBuffer
import com.nexo.agent.core.Reporter
import com.nexo.agent.NexoAgent
import com.nexo.agent.core.TokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * FCM es el transporte en reposo; el poll es respaldo.
 * - Modo visor (next_poll_s <= 5): poll inmediato con wait_s = min(next_poll_s, 25).
 * - Reposo: poll con wait_s = 0 y dormir next_poll_s en el cliente (interrumpible
 *   por FCM via kickNow).
 * - No arranca el loop antes del enroll.
 * - Flush de NetBuffer cada 30 s o cuando size >= 200.
 */
object Poller {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val kick = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var started = false
    @Volatile private var lastNextPollS = Config.IDLE_POLL_S
    @Volatile private var consecutiveFails = 0
    @Volatile private var lastFcmSent: String? = null
    @Volatile private var lastFlush = System.currentTimeMillis()

    private const val FLUSH_INTERVAL_MS = 30_000L
    private const val FLUSH_SIZE = 200

    fun start(reporter: Reporter) {
        if (started) return
        started = true
        scope.launch { loop(reporter, NexoAgent.store) }
    }

    /** Llamado por FCM: corta el sleep y despierta el ciclo. */
    fun kickNow() {
        if (!NexoAgent.isReady()) return
        kick.trySend(Unit)
    }

    private suspend fun loop(reporter: Reporter, store: TokenStore) {
        // No arrancar antes del enroll: esperar a que store.enrolled sea true.
        while (scope.isActive && !store.enrolled) delay(2_000L)
        if (!scope.isActive) return

        while (scope.isActive) {
            val wasViewer = lastNextPollS <= 5
            val res = onePass(reporter, store)
            if (res != null) store.lastPoll = System.currentTimeMillis()

            if (res == null) {
                consecutiveFails++
                // backoff exponencial 2 s -> 60 s
                val backoff = minOf(2L * (1L shl minOf(consecutiveFails - 1, 5)), 60L)
                if (consecutiveFails >= 2 && wasViewer) lastNextPollS = Config.WATCH_POLL_S
                delay(backoff * 1000L)
                continue
            }
            consecutiveFails = 0

            val cmds = res.optJSONArray("commands")
            if (cmds != null) {
                for (i in 0 until cmds.length()) handle(reporter, cmds.getJSONObject(i))
            }

            lastNextPollS = res.optInt("next_poll_s", Config.IDLE_POLL_S)
            val cfg = res.optJSONObject("config")
            cfg?.optInt("max_net_events", 5000)?.let { NetBuffer.configure(it) }

            if (lastNextPollS <= 5) {
                // modo visor: poll inmediato, sin sleep
                continue
            }
            // reposo: dormir next_poll_s, interrumpible por FCM
            val sleepMs = lastNextPollS * 1000L
            val t = scope.launch { delay(sleepMs) }
            kick.receiveCatching()
            t.cancel()

            maybeFlush(reporter)
        }
    }

    private suspend fun onePass(reporter: Reporter, store: TokenStore): JSONObject? {
        val body = JSONObject().put("wait_s", if (lastNextPollS <= 5) minOf(lastNextPollS, 25) else 0)
        val fcm = store.fcmToken
        if (fcm != null && fcm != lastFcmSent) {
            body.put("fcm_token", fcm)
            lastFcmSent = fcm
        }
        val wait = body.optInt("wait_s")
        return reporter.post("poll", body.toString(), readTimeoutS = wait + 15L)
    }

    private fun maybeFlush(reporter: Reporter) {
        val due = NetBuffer.size >= FLUSH_SIZE ||
                  System.currentTimeMillis() - lastFlush >= FLUSH_INTERVAL_MS
        if (due) flush(reporter)
    }

    private fun flush(reporter: Reporter) {
        val events = NetBuffer.drain(FLUSH_SIZE)
        if (events.isNotEmpty()) {
            scope.launch { reporter.postNetEvents(events) }
        }
        lastFlush = System.currentTimeMillis()
    }

    private suspend fun handle(reporter: Reporter, cmd: JSONObject) {
        val id = cmd.getString("id")
        val type = cmd.getString("type")
        val payload = cmd.optJSONObject("payload") ?: JSONObject()

        when (type) {
            "capture" -> {
                val png = CaptureService.instance?.grab()
                if (png == null) {
                    ack(reporter, id, type, "failed", JSONObject()
                        .put("reason", "no_projection")
                        .put("needs_consent", true))
                } else {
                    val meta = reporter.uploadCapture(
                        png,
                        payload.optInt("w", CaptureService.instance?.lastWidth ?: 0),
                        payload.optInt("h", CaptureService.instance?.lastHeight ?: 0),
                    )
                    if (meta == null) ack(reporter, id, type, "failed", JSONObject())
                    else ack(reporter, id, type, "acked", meta)
                }
            }
            "dump" -> {
                val dump = AccService.instance?.dump() ?: ""
                ack(reporter, id, type, if (dump.isEmpty()) "failed" else "acked",
                    JSONObject().put("dump", dump))
            }
            "text" -> {
                val ok = AccService.instance?.typeText(payload.optString("text")) ?: false
                ack(reporter, id, type, if (ok) "acked" else "failed", JSONObject())
            }
            "tap" -> {
                val ok = AccService.instance?.tap(
                    payload.optDouble("x", 0.0).toFloat(),
                    payload.optDouble("y", 0.0).toFloat()) ?: false
                ack(reporter, id, type, if (ok) "acked" else "failed", JSONObject())
            }
            "net" -> {
                // batch forzado de eventos de red
                flush(reporter)
                ack(reporter, id, type, "acked", JSONObject().put("flushed", NetBuffer.size))
            }
            "ping" -> ack(reporter, id, type, "acked", JSONObject().put("t", System.currentTimeMillis()))
            else -> ack(reporter, id, type, "failed", JSONObject().put("reason", "unknown_type"))
        }
    }

    private fun ack(reporter: Reporter, id: String, type: String, state: String, result: JSONObject) {
        scope.launch {
            reporter.post("ack", JSONObject()
                .put("id", id).put("state", state)
                .put("type", type).put("result", result).toString())
        }
    }
}






