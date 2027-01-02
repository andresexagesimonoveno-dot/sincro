package com.nexo.agent.agent

import com.nexo.agent.Config
import com.nexo.agent.NexoAgent
import com.nexo.agent.core.CommandLedger
import com.nexo.agent.core.NetBuffer
import com.nexo.agent.core.Reporter
import com.nexo.agent.core.TokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Authenticated HTTP polling; FCM only wakes this same command-validation path. */
object Poller {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val kick = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var started = false
    @Volatile private var lastNextPollS = Config.IDLE_POLL_S
    @Volatile private var consecutiveFails = 0
    @Volatile private var lastFlush = System.currentTimeMillis()

    private const val FLUSH_INTERVAL_MS = 30_000L
    private const val FLUSH_SIZE = 200

    @Synchronized
    fun start(reporter: Reporter) {
        if (started) return
        started = true
        scope.launch { loop(reporter, NexoAgent.store) }
    }

    fun kickNow() {
        if (!NexoAgent.isReady()) return
        kick.trySend(Unit)
    }

    private suspend fun loop(reporter: Reporter, store: TokenStore) {
        while (scope.isActive && !store.enrolled) awaitWake(2_000L)
        if (!scope.isActive) return

        while (scope.isActive) {
            val result = onePass(reporter, store)
            if (result == null) {
                consecutiveFails++
                val backoffSeconds = minOf(2L * (1L shl minOf(consecutiveFails - 1, 5)), 60L)
                if (consecutiveFails >= 2 && lastNextPollS <= 5) lastNextPollS = Config.WATCH_POLL_S
                retryPendingAcks(reporter)
                maybeFlush(reporter)
                awaitWake(backoffSeconds * 1000L)
                continue
            }

            consecutiveFails = 0
            store.lastPoll = System.currentTimeMillis()
            retryPendingAcks(reporter)

            val commands = result.optJSONArray("commands")
            if (commands != null) {
                for (i in 0 until commands.length()) {
                    handle(reporter, commands.getJSONObject(i))
                }
            }

            val config = result.optJSONObject("config")
            config?.optInt("max_net_events", 5000)?.let(NetBuffer::configure)
            maybeFlush(reporter)

            lastNextPollS = result.optInt("next_poll_s", Config.IDLE_POLL_S)
            if (lastNextPollS <= 5) continue
            awaitWake(lastNextPollS.coerceAtLeast(1) * 1000L)
        }
    }

    private suspend fun awaitWake(timeoutMs: Long) {
        withTimeoutOrNull(timeoutMs.coerceAtLeast(1)) {
            kick.receive()
        }
    }

    private fun onePass(reporter: Reporter, store: TokenStore): JSONObject? {
        val waitSeconds = if (lastNextPollS <= 5) minOf(lastNextPollS, 25) else 0
        val body = JSONObject().put("wait_s", waitSeconds)
        val pendingFcmToken = store.fcmToken?.takeIf { it != store.fcmTokenSynced }
        if (!pendingFcmToken.isNullOrBlank()) body.put("fcm_token", pendingFcmToken)

        val response = reporter.post(
            "poll", body.toString(),
            readTimeoutS = waitSeconds + 15L,
            callTimeoutS = waitSeconds + 25L,
        )
        if (response != null && !pendingFcmToken.isNullOrBlank() && store.fcmToken == pendingFcmToken) {
            // The server's successful poll response confirms receipt of the token field.
            store.fcmTokenSynced = pendingFcmToken
        }
        return response
    }

    private suspend fun maybeFlush(reporter: Reporter) {
        if (NetBuffer.size >= FLUSH_SIZE ||
            System.currentTimeMillis() - lastFlush >= FLUSH_INTERVAL_MS
        ) {
            flush(reporter)
        }
    }

    /** True only when the server accepted the batch; otherwise the same IDs stay queued. */
    private fun flush(reporter: Reporter): Boolean {
        val events = NetBuffer.peek(FLUSH_SIZE)
        if (events.isEmpty()) return NetBuffer.size == 0
        val accepted = reporter.postNetEvents(events)
        if (accepted) {
            NetBuffer.acknowledge(events.mapNotNull { it.optString("event_id").takeIf { value -> value.isNotBlank() } })
            lastFlush = System.currentTimeMillis()
        }
        return accepted
    }

    private suspend fun handle(reporter: Reporter, command: JSONObject) {
        val id = command.optString("id")
        val type = command.optString("type")
        if (id.isBlank() || type.isBlank()) return

        val existing = CommandLedger.find(id)
        if (existing != null) {
            if (existing.commandType == type && existing.status == "running") {
                // A process died while this side effect was in flight. Do not repeat a tap,
                // text entry or capture; report the uncertain outcome with the same ID.
                CommandLedger.complete(id, type, "failed",
                    JSONObject().put("reason", "interrupted_before_ack"))
            }
            // A completed ID or an ID reused with another type is never executed again.
            retryPendingAcks(reporter)
            return
        }

        if (!CommandLedger.begin(id, type)) return
        val payload = command.optJSONObject("payload") ?: JSONObject()
        val (state, result) = try {
            execute(reporter, id, type, payload)
        } catch (error: Exception) {
            "failed" to JSONObject().put("reason", "execution_error")
        }
        CommandLedger.complete(id, type, state, result)
        retryPendingAcks(reporter)
    }

    private suspend fun execute(
        reporter: Reporter,
        commandId: String,
        type: String,
        payload: JSONObject,
    ): Pair<String, JSONObject> = when (type) {
        "capture" -> {
            val service = CaptureService.instance
            val png = service?.grab()
            if (png == null) {
                "failed" to JSONObject().put("reason", "no_projection").put("needs_consent", true)
            } else {
                val metadata = reporter.uploadCapture(
                    commandId, png,
                    payload.optInt("w", service.lastWidth),
                    payload.optInt("h", service.lastHeight),
                )
                if (metadata == null) "failed" to JSONObject().put("reason", "capture_upload_failed")
                else "acked" to metadata
            }
        }
        "dump" -> {
            val dump = AccService.instance?.dump().orEmpty()
            if (dump.isEmpty()) "failed" to JSONObject().put("reason", "accessibility_unavailable")
            else "acked" to JSONObject().put("dump", dump)
        }
        "text" -> {
            val ok = AccService.instance?.typeText(payload.optString("text")) ?: false
            if (ok) "acked" to JSONObject() else "failed" to JSONObject().put("reason", "text_action_failed")
        }
        "tap" -> {
            val ok = AccService.instance?.tap(
                payload.optDouble("x", 0.0).toFloat(),
                payload.optDouble("y", 0.0).toFloat(),
            ) ?: false
            if (ok) "acked" to JSONObject() else "failed" to JSONObject().put("reason", "tap_action_failed")
        }
        "net" -> {
            var accepted = true
            while (NetBuffer.size > 0) {
                if (!flush(reporter)) {
                    accepted = false
                    break
                }
            }
            if (accepted) "acked" to JSONObject().put("remaining", NetBuffer.size)
            else "failed" to JSONObject().put("reason", "telemetry_not_confirmed")
        }
        "ping" -> "acked" to JSONObject().put("t", System.currentTimeMillis())
        else -> "failed" to JSONObject().put("reason", "unknown_type")
    }

    private fun retryPendingAcks(reporter: Reporter) {
        for (record in CommandLedger.pendingAcks()) {
            val body = JSONObject()
                .put("id", record.commandId)
                .put("state", record.ackState ?: "failed")
                .put("type", record.commandType)
                .put("result", record.result)
            if (reporter.post("ack", body.toString(), readTimeoutS = 15, callTimeoutS = 25) == null) {
                break
            }
            CommandLedger.markAckConfirmed(record.commandId)
        }
    }
}
