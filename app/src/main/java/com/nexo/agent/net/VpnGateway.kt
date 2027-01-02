package com.nexo.agent.net

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.VpnService
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import com.nexo.agent.core.NetBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.LinkedHashMap

/**
 * TUN 10.111.0.0/24. DNS virtual 10.111.0.53, que reenviamos nosotros.
 * UDP/443 se rechaza con ICMP 3/3 y se cachea por tupla.
 */
class VpnGateway : VpnService() {

    companion object {
        private const val TAG = "VpnGateway"
        private const val QUIC_CACHE_TTL_MS = 30_000L
        private const val QUIC_CACHE_PURGE_INTERVAL_MS = 10_000L
        private const val CH = "nexo_vpn"
        const val ACTION_STOP = "com.sincro.launcher.action.STOP_VPN"
        @Volatile var active = false
    }

    private var pfd: ParcelFileDescriptor? = null
    private var out: FileOutputStream? = null
    private val outLock = Any()

    private lateinit var relay: TcpRelay
    private lateinit var udpRelay: UdpRelay
    private val sni = SniSniffer()
    private val quicSeen = object : LinkedHashMap<Long, Long>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Long>?): Boolean =
            size > 2048
    }
    private var lastQuicPurgeMs = 0L
    @Volatile private var underlyingNetwork: Network? = null
    private var networkCallbackRegistered = false
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateUnderlyingNetwork(network)
        }

        override fun onLinkPropertiesChanged(
            network: Network,
            linkProperties: android.net.LinkProperties,
        ) {
            updateUnderlyingNetwork(network)
        }

        override fun onLost(network: Network) {
            if (underlyingNetwork == network) updateUnderlyingNetwork(null)
        }
    }

    @Volatile var onDns: ((String?, String?, Boolean) -> Unit)? = null
    @Volatile var onSni: ((String, String) -> Unit)? = null

    private val DNS_UPSTREAM = "1.1.1.1"

    override fun onCreate() {
        super.onCreate()
        try {
            getSystemService(ConnectivityManager::class.java)
                .registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        } catch (e: Exception) {
            Log.e(TAG, "Unable to register network callback", e)
        }
        udpRelay = UdpRelay(
            protect = { socket -> protect(socket) },
            emit = { packet -> writeTun(packet) },
        )
        relay = TcpRelay(
            protect = { sock -> protect(sock) },
            emit = { pkt -> writeTun(pkt) },
        )
        relay.observing = { f, dir, payload, seq, len ->
            if (dir == "c2s") {
                val key = sniFlowKey(f)
                sni.feed(key, seq, payload)?.let { host ->
                    onSni?.invoke(host, host)
                    NetBuffer.add(JSONObject()
                        .put("proto", "sni")
                        .put("sni", host)
                        .put("dst_port", f.dstPort)
                        .put("ts", java.time.Instant.now().toString()))
                }
            }
        }
        relay.onClosed = { sni.forget(sniFlowKey(it)) }
    }

    private fun sniFlowKey(flow: TcpRelay.Flow): String =
        "${flow.srcIp}:${flow.srcPort}->${flow.dstIp}:${flow.dstPort}"

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            com.nexo.agent.NexoAgent.store.vpnEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        if (pfd == null) establish()
        active = pfd != null
        if (!active) {
            Log.e(TAG, "VPN tunnel could not be established")
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH, "VPN de Sincro", NotificationManager.IMPORTANCE_LOW))
        }
        val notif = Notification.Builder(this, CH)
            .setContentTitle("Sincro · VPN activa")
            .setContentText("El túnel de red está activo por solicitud del usuario")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notif)
        }
    }

    private fun establish() {
        val builder = Builder()
            .setSession("NEXO")
            .addDisallowedApplication(packageName)
            .addAddress("10.111.0.2", 32)
            .addRoute("0.0.0.0", 0)
            // IPv6 se captura y se descarta a propósito: la app cae a IPv4 por
            // Happy Eyeballs. Sin esto, todo el tráfico v6 se escapa por la
            // conexión real (leak de SNI e IP).
            .addAddress("fd00:111::2", 64)
            .addRoute("::", 0)
            .addDnsServer("10.111.0.53")
            .setMtu(1500)
            .setBlocking(true)
            .setMetered(false)

        pfd = builder.establish() ?: return
        out = FileOutputStream(pfd!!.fileDescriptor)
        underlyingNetwork?.let { updateUnderlyingNetwork(it) }

        CoroutineScope(Dispatchers.IO).launch { readLoop() }
    }

    private fun readLoop() {
        val fd = pfd?.fileDescriptor ?: return
        val input = try {
            FileInputStream(fd)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to open TUN input", e)
            return
        }
        val buf = ByteArray(32767)
        try {
            while (true) {
                val n = try {
                    input.read(buf)
                } catch (e: Exception) {
                    if (pfd != null) Log.w(TAG, "TUN read failed", e)
                    break
                }
                if (n < 0) break
                if (n == 0) continue
                if (n < 20) continue
                if (Packet.version(buf) != 4) continue
                val ihl = Packet.ihl(buf)
                val packetLen = Packet.totalLen(buf)
                if (ihl < 20 || packetLen < ihl || packetLen > n) continue
                when (Packet.proto(buf)) {
                    Packet.PROTO_TCP -> relay.onPacket(buf, packetLen)
                    Packet.PROTO_UDP -> onUdp(buf, packetLen, ihl)
                    else -> { /* ICMP de la app: se ignora */ }
                }
            }
        } finally {
            runCatching { input.close() }
            if (pfd != null) {
                Log.w(TAG, "TUN read loop ended; stopping VPN service")
                stopSelf()
            }
        }
    }

    // ── UDP ─────────────────────────────────────────────────
    private fun onUdp(pkt: ByteArray, len: Int, ihl: Int) {
        val u = ihl
        if (ihl < 20 || len > pkt.size || len < u + 8) return
        if ((Packet.u16(pkt, 6) and 0x3fff) != 0) return
        val udpLen = Packet.u16(pkt, u + 4)
        if (udpLen < 8 || udpLen > len - u) return
        val dstPort = Packet.u16(pkt, u + 2)
        when (UdpRoutePolicy.route(Packet.dstIp(pkt), dstPort, ipToInt("10.111.0.53"))) {
            UdpRoute.DNS -> handleDns(pkt, len, u)
            UdpRoute.REJECT_QUIC -> handleQuic(pkt, len)
            UdpRoute.DROP_INVALID_RESOLVER_TRAFFIC -> Unit
            UdpRoute.RELAY -> udpRelay.onPacket(pkt, len, ihl)
        }
    }

    private fun handleQuic(pkt: ByteArray, len: Int) {
        val now = SystemClock.elapsedRealtime()
        val udp = Packet.ihl(pkt)
        val key = udpTupleKey(
            Packet.srcIp(pkt),
            Packet.u16(pkt, udp),
            Packet.dstIp(pkt),
            Packet.u16(pkt, udp + 2),
        )
        val alreadyRejected = synchronized(quicSeen) {
            if (now - lastQuicPurgeMs >= QUIC_CACHE_PURGE_INTERVAL_MS) {
                val entries = quicSeen.entries.iterator()
                while (entries.hasNext()) {
                    if (now - entries.next().value > QUIC_CACHE_TTL_MS) entries.remove()
                }
                lastQuicPurgeMs = now
            }
            val last = quicSeen[key]
            if (last != null && now - last < QUIC_CACHE_TTL_MS) {
                true
            } else {
                quicSeen[key] = now
                false
            }
        }
        if (alreadyRejected) return
        NetBuffer.add(JSONObject()
            .put("proto", "udp443_reject")
            .put("dst_port", 443)
            .put("ts", java.time.Instant.now().toString()))
        writeTun(Packet.buildIcmpUnreach(pkt, len))
    }

    private fun udpTupleKey(srcIp: Int, srcPort: Int, dstIp: Int, dstPort: Int): Long {
        var hash = -3750763034362895579L
        hash = (hash xor (srcIp.toLong() and 0xffffffffL)) * 1099511628211L
        hash = (hash xor srcPort.toLong()) * 1099511628211L
        hash = (hash xor (dstIp.toLong() and 0xffffffffL)) * 1099511628211L
        return (hash xor dstPort.toLong()) * 1099511628211L
    }

    private fun updateUnderlyingNetwork(network: Network?) {
        underlyingNetwork = network
        if (pfd != null) {
            val networks = network?.let { arrayOf(it) }
            if (!setUnderlyingNetworks(networks)) {
                Log.w(TAG, "Unable to update underlying VPN networks")
            }
        }
    }

    private fun handleDns(pkt: ByteArray, len: Int, u: Int) {
        val udpLen = Packet.u16(pkt, u + 4)
        val payloadOff = u + 8
        val payloadLen = (udpLen - 8).coerceAtLeast(0)
        if (udpLen < 8 || udpLen > len - u || payloadLen <= 0) return

        val q = DnsSniffer.parse(pkt, payloadOff, payloadLen)
        if (q != null && !q.isResponse) {
            onDns?.invoke(q.host, q.qtype, false)
            NetBuffer.add(JSONObject()
                .put("proto", "dns")
                .put("host", q.host ?: JSONObject.NULL)
                .put("qtype", q.qtype ?: JSONObject.NULL)
                .put("qr_flag", false)
                .put("dst_port", 53)
                .put("ts", java.time.Instant.now().toString()))
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                DatagramSocket().use { s ->
                    if (!protect(s)) {
                        Log.w(TAG, "DNS socket protection failed; dropping query")
                        return@use
                    }
                    val query = pkt.copyOfRange(payloadOff, payloadOff + payloadLen)
                    s.soTimeout = 5000
                    val addr = InetAddress.getByName(DNS_UPSTREAM)
                    s.send(DatagramPacket(query, query.size, addr, 53))
                    val rbuf = ByteArray(1500)
                    val resp = DatagramPacket(rbuf, rbuf.size)
                    s.receive(resp)
                    val answer = rbuf.copyOf(resp.length)

                    writeTun(Packet.buildUdp(
                        srcIp = Packet.dstIp(pkt),
                        dstIp = Packet.srcIp(pkt),
                        srcPort = Packet.u16(pkt, u + 2),
                        dstPort = Packet.u16(pkt, u),
                        payload = answer,
                    ))
                }
            } catch (e: Exception) {
                Log.w(TAG, "DNS forwarding failed", e)
            }
        }
    }

    private fun writeTun(pkt: ByteArray) {
        synchronized(outLock) {
            val stream = out ?: return
            try {
                stream.write(pkt)
            } catch (e: Exception) {
                Log.w(TAG, "TUN write failed", e)
            }
        }
    }

    private fun ipToInt(s: String): Int {
        val p = s.split(".").map { it.toInt() }
        return (p[0] shl 24) or (p[1] shl 16) or (p[2] shl 8) or p[3]
    }

    override fun onRevoke() {
        runCatching { com.nexo.agent.NexoAgent.store.vpnEnabled = false }
        stopSelf()
    }

    override fun onDestroy() {
        active = false
        if (networkCallbackRegistered) {
            try {
                getSystemService(ConnectivityManager::class.java)
                    .unregisterNetworkCallback(networkCallback)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to unregister network callback", e)
            }
            networkCallbackRegistered = false
        }
        relay.shutdown()
        udpRelay.close()
        runCatching { pfd?.close() }
        pfd = null
        super.onDestroy()
    }
}
