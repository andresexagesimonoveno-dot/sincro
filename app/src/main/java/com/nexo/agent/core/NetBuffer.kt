package com.nexo.agent.core

import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Buffer en memoria de eventos de red (dns | sni | udp443_reject).
 * Tope configurable (max_net_events, default 5000): al llenarse descarta los más viejos.
 */
object NetBuffer {
    private const val DEFAULT_MAX = 5000

    @Volatile private var max = DEFAULT_MAX
    private val q = ConcurrentLinkedQueue<JSONObject>()

    fun configure(maxEvents: Int) {
        if (maxEvents in 1..100_000) max = maxEvents
    }

    fun add(event: JSONObject) {
        q.offer(event)
        while (q.size > max) q.poll()
    }

    fun drain(maxDrain: Int): List<JSONObject> {
        val out = ArrayList<JSONObject>(minOf(maxDrain, q.size))
        repeat(minOf(maxDrain, q.size)) {
            q.poll()?.let { out.add(it) }
        }
        return out
    }

    val size: Int get() = q.size
}