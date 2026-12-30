package com.nexo.agent.net

import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.logging.Level
import java.util.logging.Logger
import com.nexo.agent.Config

/**
 * Endpoint TCP falso. Recibe segmentos del tun, los entrega a un Socket real
 * (protegido con protect()) y devuelve las respuestas con secuencias y
 * checksums coherentes. Ventana FIJA, MSS 1400, sin negociar.
 */
class TcpRelay(
    private val protect: (Socket) -> Boolean,
    private val emit: (ByteArray) -> Unit,
) {
    data class FlowKey(val srcIp: Int, val srcPort: Int, val dstIp: Int, val dstPort: Int)

    private val flows = ConcurrentHashMap<FlowKey, Flow>()
    private val pool = Executors.newCachedThreadPool { r ->
        Thread(r, "nexo-flow").also { it.isDaemon = true }
    }

    @Volatile var observing: ((Flow, String, ByteArray, Int, Int) -> Unit)? = null
    @Volatile var onClosed: ((Flow) -> Unit)? = null

    /** Llamado desde el hilo del tun. */
    fun onPacket(pkt: ByteArray, len: Int) {
        if (len < 20 || len > pkt.size) return
        if (Packet.version(pkt) != 4) return
        val ihl = Packet.ihl(pkt)
        if (ihl < 20 || len < ihl + Packet.TCP_HDR) return
        if (Packet.proto(pkt) != Packet.PROTO_TCP) return

        val srcIp = Packet.srcIp(pkt)
        val dstIp = Packet.dstIp(pkt)
        val t = ihl
        val srcPort = Packet.tcpSrcPort(pkt, t)
        val dstPort = Packet.tcpDstPort(pkt, t)
        val flags = Packet.tcpFlags(pkt, t)
        val seq = Packet.tcpSeq(pkt, t)
        val off = Packet.tcpDataOff(pkt, t)
        if (off < Packet.TCP_HDR || len < ihl + off) return
        val dataLen = len - ihl - off
        val payloadOff = t + off

        val k = FlowKey(srcIp, srcPort, dstIp, dstPort)
        var f = flows[k]

        if ((flags and Packet.SYN) != 0 && (flags and Packet.ACK) == 0) {
            if (f != null) return
            f = Flow(k, srcIp, dstIp, srcPort, dstPort, seq + 1, randomIsn())
            flows[k] = f
            f.sendFlags = Packet.SYN or Packet.ACK
            f.flushControl()
            f.openAsync()
            return
        }

        if (f == null) { sendRstRaw(srcIp, dstIp, srcPort, dstPort, seq, 0); return }

        if ((flags and Packet.RST) != 0) { f.close(); flows.remove(k); return }

        if (dataLen > 0) {
            val payload = pkt.copyOfRange(payloadOff, payloadOff + dataLen)
            observing?.invoke(f, "c2s", payload, seq, dataLen)
            f.onAppData(seq, payload, dataLen)
        }

        if ((flags and Packet.FIN) != 0) {
            f.appFin = true
            f.appSeq = seq + dataLen + 1
            f.flushControl()
            f.close()
            flows.remove(k)
        }
    }

    companion object {
        const val WINDOW = 65535
        private val LOGGER: Logger = Logger.getLogger(TcpRelay::class.java.name)
    }

    private fun randomIsn(): Int =
        ((System.nanoTime() and 0x7fffffff) or 1).toInt()

    fun shutdown() {
        flows.values.forEach { it.close() }
        pool.shutdownNow()
        try {
            pool.awaitTermination(1, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun sendRst(f: Flow) = sendRstRaw(f.srcIp, f.dstIp, f.srcPort, f.dstPort, f.appSeq, f.ourSeq)

    private fun sendRstRaw(srcIp: Int, dstIp: Int, srcPort: Int, dstPort: Int, ack: Int, seq: Int) {
        emit(Packet.buildTcp(
            srcIp = dstIp, dstIp = srcIp, srcPort = dstPort, dstPort = srcPort,
            seq = seq, ack = ack, flags = Packet.RST or Packet.ACK, window = 0,
        ))
    }

    inner class Flow(
        val k: FlowKey,
        val srcIp: Int, val dstIp: Int,
        val srcPort: Int, val dstPort: Int,
        @Volatile var appSeq: Int,
        @Volatile var ourSeq: Int,
    ) {
        private val sock = Socket()
        private val outQ = LinkedBlockingQueue<ByteArray>()
        @Volatile private var closed = false
        @Volatile var appFin = false

        var sendFlags: Int = 0

        fun openAsync() {
            try {
                pool.execute {
                    val ok = try {
                        if (!protect(sock)) throw SocketException("VpnService.protect failed")
                        sock.tcpNoDelay = true
                        sock.connect(InetSocketAddress(addr(dstIp), dstPort), 5000)
                        true
                    } catch (e: Exception) {
                        LOGGER.log(Level.FINE, "TCP flow connect failed", e)
                        false
                    }
                    if (!ok) {
                        if (!closed) sendRst(this)
                        close()
                        return@execute
                    }
                    if (!closed) startPumps()
                }
            } catch (e: java.util.concurrent.RejectedExecutionException) {
                LOGGER.log(Level.FINE, "TCP flow rejected during shutdown", e)
                sendRst(this)
                close()
            }
        }

        private fun addr(ip: Int): InetAddress = InetAddress.getByAddress(
            byteArrayOf(
                (ip ushr 24).toByte(), (ip ushr 16).toByte(),
                (ip ushr 8).toByte(), ip.toByte(),
            )
        )

        fun flushControl() {
            val mss = if ((sendFlags and Packet.SYN) != 0) com.nexo.agent.Config.MSS else null
            emit(Packet.buildTcp(
                srcIp = dstIp, dstIp = srcIp, srcPort = dstPort, dstPort = srcPort,
                seq = ourSeq, ack = appSeq, flags = sendFlags, window = WINDOW,
                mssOption = mss,
            ))
            if ((sendFlags and Packet.SYN) != 0) ourSeq += 1
            sendFlags = 0
        }

        fun onAppData(seq: Int, payload: ByteArray, len: Int) {
            val diff = Packet.seqDiff(seq, appSeq)
            if (diff > 0) {
                // hueco: pedir retransmisión con un ACK duplicado
                sendAck()
                return
            }
            val skip = -diff
            val useLen = len - skip
            if (useLen > 0) {
                val chunk = if (skip == 0) payload else payload.copyOfRange(skip, len)
                outQ.offer(chunk)
                appSeq = seq + len
            }
            sendAck()
        }

        fun sendAck() {
            emit(Packet.buildTcp(
                srcIp = dstIp, dstIp = srcIp, srcPort = dstPort, dstPort = srcPort,
                seq = ourSeq, ack = appSeq, flags = Packet.ACK, window = WINDOW,
            ))
        }

        private fun sendData(chunk: ByteArray, n: Int) {
            emit(Packet.buildTcp(
                srcIp = dstIp, dstIp = srcIp, srcPort = dstPort, dstPort = srcPort,
                seq = ourSeq, ack = appSeq, flags = Packet.PSH or Packet.ACK,
                window = WINDOW, payload = chunk, payloadOff = 0, payloadLen = n,
            ))
            ourSeq += n
        }

        private var writer: Thread? = null
        private var reader: Thread? = null

        fun startPumps() {
            writer = Thread {
                while (!closed) {
                    val c = try {
                        outQ.take()
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                    try {
                        sock.getOutputStream().write(c)
                    } catch (e: Exception) {
                        if (!closed) LOGGER.log(Level.FINE, "TCP flow write failed", e)
                        close()
                    }
                }
            }.also { it.isDaemon = true; it.start() }

            reader = Thread {
                val buf = ByteArray(Config.MSS)
                try {
                    val ins: InputStream = sock.getInputStream()
                    while (!closed) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        if (n == 0) continue
                        observing?.invoke(this, "s2c", buf.copyOf(n), 0, n)
                        // trocear a MSS para respetar el límite del tun
                        var sent = 0
                        while (sent < n) {
                            val take = minOf(Config.MSS, n - sent)
                            val part = if (sent == 0) buf else buf.copyOfRange(sent, sent + take)
                            sendData(part, take)
                            sent += take
                        }
                    }
                } catch (e: Exception) {
                    if (!closed) LOGGER.log(Level.FINE, "TCP flow read failed", e)
                } finally {
                    if (!closed) {
                        emit(Packet.buildTcp(
                            srcIp = dstIp, dstIp = srcIp, srcPort = dstPort, dstPort = srcPort,
                            seq = ourSeq, ack = appSeq, flags = Packet.FIN or Packet.ACK,
                            window = WINDOW,
                        ))
                        ourSeq += 1
                    }
                    close()
                }
            }.also { it.isDaemon = true; it.start() }
        }

        @Synchronized
        fun close() {
            if (closed) return
            closed = true
            runCatching { sock.close() }
            outQ.offer(ByteArray(0))
            flows.remove(k, this)
            onClosed?.invoke(this)
        }
    }

}