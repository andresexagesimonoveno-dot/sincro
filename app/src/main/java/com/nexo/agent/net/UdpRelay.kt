package com.nexo.agent.net

import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Relays IPv4 UDP flows other than the DNS virtual endpoint and UDP/443.
 * Sockets are protected from VPN routing before they are connected. Flow count
 * and idle lifetime are bounded so a peer cannot grow the process indefinitely.
 */
class UdpRelay(
    private val protect: (DatagramSocket) -> Boolean,
    private val emit: (ByteArray) -> Unit,
    private val maxFlows: Int = 256,
    private val idleTimeoutMs: Long = 60_000L,
) : Closeable {

    data class FlowKey(val srcIp: Int, val srcPort: Int, val dstIp: Int, val dstPort: Int)

    private val flows = ConcurrentHashMap<FlowKey, Flow>()
    private val lock = Any()
    private val readers = ThreadPoolExecutor(
        2, 8, 30, TimeUnit.SECONDS, ArrayBlockingQueue(256),
        { task -> Thread(task, "sincro-udp-relay").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    )

    fun onPacket(packet: ByteArray, packetLen: Int, ipHeaderLen: Int) {
        if (ipHeaderLen < 20 || packetLen > packet.size || packetLen < ipHeaderLen + 8) return
        if (Packet.version(packet) != 4 || Packet.proto(packet) != Packet.PROTO_UDP) return
        // Fragmented IPv4 datagrams must be reassembled before UDP parsing; this relay
        // deliberately drops them rather than forwarding truncated or misassociated data.
        if ((Packet.u16(packet, 6) and 0x3fff) != 0) return
        val udpLen = Packet.u16(packet, ipHeaderLen + 4)
        if (udpLen < 8 || udpLen > packetLen - ipHeaderLen) return

        val srcPort = Packet.u16(packet, ipHeaderLen)
        val dstPort = Packet.u16(packet, ipHeaderLen + 2)
        // DNS and UDP/443 are handled by their existing dedicated policy in VpnGateway.
        if (dstPort == 53 || dstPort == 443) return
        val key = FlowKey(
            Packet.srcIp(packet), srcPort,
            Packet.dstIp(packet), dstPort,
        )
        val payloadOffset = ipHeaderLen + 8
        val payload = packet.copyOfRange(payloadOffset, ipHeaderLen + udpLen)
        val flow = getOrCreate(key) ?: return
        flow.send(payload)
    }

    private fun getOrCreate(key: FlowKey): Flow? = synchronized(lock) {
        flows[key]?.let { return@synchronized it }
        pruneExpired()
        if (flows.size >= maxFlows) {
            val oldest = flows.values.minByOrNull { it.lastActivityMs }
            oldest?.close()
        }
        val socket = DatagramSocket(null)
        try {
            if (!protect(socket)) throw IllegalStateException("VPN socket protection failed")
            socket.bind(InetSocketAddress(0))
            socket.connect(InetAddress.getByAddress(ipBytes(key.dstIp)), key.dstPort)
            socket.soTimeout = 5_000
            val flow = Flow(key, socket)
            flows[key] = flow
            try {
                readers.execute { flow.readLoop() }
            } catch (e: RejectedExecutionException) {
                flow.close()
                return@synchronized null
            }
            flow
        } catch (_: Exception) {
            runCatching { socket.close() }
            null
        }
    }

    private fun pruneExpired() {
        val now = System.currentTimeMillis()
        flows.values.forEach { flow ->
            if (now - flow.lastActivityMs >= idleTimeoutMs) flow.close()
        }
    }

    private fun ipBytes(ip: Int): ByteArray = byteArrayOf(
        (ip ushr 24).toByte(), (ip ushr 16).toByte(), (ip ushr 8).toByte(), ip.toByte(),
    )

    private inner class Flow(val key: FlowKey, private val socket: DatagramSocket) {
        @Volatile var lastActivityMs: Long = System.currentTimeMillis()
            private set
        @Volatile private var closed = false

        fun send(payload: ByteArray) {
            if (closed) return
            try {
                synchronized(socket) {
                    if (!closed) {
                        socket.send(DatagramPacket(payload, payload.size))
                        lastActivityMs = System.currentTimeMillis()
                    }
                }
            } catch (_: Exception) {
                close()
            }
        }

        fun readLoop() {
            val buffer = ByteArray(65_507)
            try {
                while (!closed) {
                    val response = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(response)
                        lastActivityMs = System.currentTimeMillis()
                        emit(Packet.buildUdp(
                            srcIp = key.dstIp,
                            dstIp = key.srcIp,
                            srcPort = key.dstPort,
                            dstPort = key.srcPort,
                            payload = response.data,
                            payloadOff = response.offset,
                            payloadLen = response.length,
                        ))
                    } catch (_: SocketTimeoutException) {
                        if (System.currentTimeMillis() - lastActivityMs >= idleTimeoutMs) break
                    }
                }
            } catch (_: Exception) {
                // A closed socket is the normal path when a flow expires.
            } finally {
                close()
            }
        }

        fun close() {
            if (closed) return
            closed = true
            runCatching { socket.close() }
            flows.remove(key, this)
        }
    }

    override fun close() {
        flows.values.toList().forEach { it.close() }
        readers.shutdownNow()
        runCatching { readers.awaitTermination(1, TimeUnit.SECONDS) }
    }
}
