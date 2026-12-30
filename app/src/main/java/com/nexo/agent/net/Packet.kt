package com.nexo.agent.net

/** Helpers de IPv4/TCP/UDP y checksums. Big-endian everywhere. */
object Packet {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17
    const val PROTO_ICMP = 1

    fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xff
    fun u16(b: ByteArray, i: Int): Int = (u8(b, i) shl 8) or u8(b, i + 1)
    fun u32(b: ByteArray, i: Int): Int =
        (u8(b, i) shl 24) or (u8(b, i + 1) shl 16) or (u8(b, i + 2) shl 8) or u8(b, i + 3)

    fun putU16(b: ByteArray, i: Int, v: Int) {
        b[i] = ((v shr 8) and 0xff).toByte()
        b[i + 1] = (v and 0xff).toByte()
    }

    fun putU32(b: ByteArray, i: Int, v: Int) {
        b[i] = ((v shr 24) and 0xff).toByte()
        b[i + 1] = ((v shr 16) and 0xff).toByte()
        b[i + 2] = ((v shr 8) and 0xff).toByte()
        b[i + 3] = (v and 0xff).toByte()
    }

    fun version(b: ByteArray): Int = (u8(b, 0) shr 4) and 0x0f
    fun ihl(b: ByteArray): Int = (u8(b, 0) and 0x0f) * 4
    fun totalLen(b: ByteArray): Int = u16(b, 2)
    fun proto(b: ByteArray): Int = u8(b, 9)
    fun srcIp(b: ByteArray): Int = u32(b, 12)
    fun dstIp(b: ByteArray): Int = u32(b, 16)

    /** Checksum Internet (RFC 1071). Devuelve el valor ya invertido. */
    fun checksum(b: ByteArray, off: Int, len: Int, init: Long = 0): Int {
        var sum = init
        var i = off
        var n = len
        while (n > 1) {
            sum += ((u8(b, i) shl 8) or u8(b, i + 1)).toLong()
            i += 2; n -= 2
        }
        if (n == 1) sum += (u8(b, i) shl 8).toLong()
        while ((sum shr 16) != 0L) sum = (sum and 0xffff) + (sum shr 16)
        return sum.inv().toInt() and 0xffff
    }

    /** Pseudo-header para TCP/UDP sobre IPv4. */
    private fun pseudo(src: Int, dst: Int, proto: Int, len: Int): Long {
        var s = 0L
        s += ((src ushr 16) and 0xffff).toLong()
        s += (src and 0xffff).toLong()
        s += ((dst ushr 16) and 0xffff).toLong()
        s += (dst and 0xffff).toLong()
        s += proto.toLong()
        s += len.toLong()
        return s
    }

    fun tcpChecksum(src: Int, dst: Int, seg: ByteArray, segOff: Int, segLen: Int): Int =
        checksum(seg, segOff, segLen, pseudo(src, dst, PROTO_TCP, segLen))

    fun udpChecksum(src: Int, dst: Int, seg: ByteArray, segOff: Int, segLen: Int): Int {
        val c = checksum(seg, segOff, segLen, pseudo(src, dst, PROTO_UDP, segLen))
        return if (c == 0) 0xffff else c        // 0 significa "sin checksum" en UDP
    }

    /** Construye un IPv4+TCP completo listo para escribir al tun. */
    fun buildTcp(
        srcIp: Int, dstIp: Int,
        srcPort: Int, dstPort: Int,
        seq: Int, ack: Int,
        flags: Int, window: Int,
        payload: ByteArray? = null, payloadOff: Int = 0, payloadLen: Int = 0,
        mssOption: Int? = null,
    ): ByteArray {
        val optLen = if (mssOption != null) 4 else 0
        val tcpHdrLen = 20 + optLen
        val tcpLen = tcpHdrLen + payloadLen
        val total = 20 + tcpLen
        val p = ByteArray(total)

        // IPv4
        p[0] = 0x45
        putU16(p, 2, total)
        putU16(p, 4, 0)          // id
        putU16(p, 6, 0x4000)     // DF
        p[8] = 64                // TTL
        p[9] = PROTO_TCP.toByte()
        putU32(p, 12, srcIp)
        putU32(p, 16, dstIp)
        putU16(p, 10, checksum(p, 0, 20))            // IPv4 header checksum

        val t = 20
        putU16(p, t + 0, srcPort)
        putU16(p, t + 2, dstPort)
        putU32(p, t + 4, seq)
        putU32(p, t + 8, ack)
        p[t + 12] = ((tcpHdrLen / 4) shl 4).toByte() // data offset en unidades de 4 B
        p[t + 13] = flags.toByte()
        putU16(p, t + 14, window)
        putU16(p, t + 16, 0)                         // checksum (placeholder)
        putU16(p, t + 18, 0)                         // urgent pointer

        if (optLen > 0 && mssOption != null) {
            p[t + 20] = 0x02                          // kind = MSS
            p[t + 21] = 0x04                          // len = 4
            putU16(p, t + 22, mssOption)
        }

        if (payloadLen > 0 && payload != null)
            System.arraycopy(payload, payloadOff, p, t + tcpHdrLen, payloadLen)

        putU16(p, t + 16, tcpChecksum(srcIp, dstIp, p, t, tcpLen))
        return p
    }

    /** IPv4 + UDP completo. */
    fun buildUdp(
        srcIp: Int, dstIp: Int,
        srcPort: Int, dstPort: Int,
        payload: ByteArray, payloadOff: Int = 0, payloadLen: Int = payload.size,
    ): ByteArray {
        val udpLen = 8 + payloadLen
        val total = 20 + udpLen
        val p = ByteArray(total)

        p[0] = 0x45
        putU16(p, 2, total)
        putU16(p, 6, 0x4000)
        p[8] = 64
        p[9] = PROTO_UDP.toByte()
        putU32(p, 12, srcIp)
        putU32(p, 16, dstIp)
        putU16(p, 10, checksum(p, 0, 20))

        val u = 20
        putU16(p, u + 0, srcPort)
        putU16(p, u + 2, dstPort)
        putU16(p, u + 4, udpLen)
        putU16(p, u + 6, 0)
        System.arraycopy(payload, payloadOff, p, u + 8, payloadLen)
        putU16(p, u + 6, udpChecksum(srcIp, dstIp, p, u, udpLen))
        return p
    }

    /**
     * IPv4 + ICMP Destination Unreachable (type 3, code 3 = port unreachable),
     * con el header original + 8 bytes del datagrama. Se usa para matar QUIC.
     */
    fun buildIcmpUnreach(origIp: ByteArray, origLen: Int): ByteArray {
        val ihl = ihl(origIp)
        val quoted = minOf(ihl + 8, origLen)
        val total = 20 + 8 + quoted
        val p = ByteArray(total)

        // el ICMP vuelve: src = dst original, dst = src original
        val s = dstIp(origIp)
        val d = srcIp(origIp)

        p[0] = 0x45
        putU16(p, 2, total)
        putU16(p, 6, 0x4000)
        p[8] = 64
        p[9] = PROTO_ICMP.toByte()
        putU32(p, 12, s)
        putU32(p, 16, d)
        putU16(p, 10, checksum(p, 0, 20))

        val ic = 20
        p[ic + 0] = 3                    // dest unreachable
        p[ic + 1] = 3                    // port unreachable
        putU16(p, ic + 2, 0)             // checksum placeholder
        putU32(p, ic + 4, 0)             // unused
        System.arraycopy(origIp, 0, p, ic + 8, quoted)

        putU16(p, ic + 2, checksum(p, ic, 8 + quoted))
        return p
    }

    // ── Flags TCP ────────────────────────────────────────────
    const val FIN = 0x01
    const val SYN = 0x02
    const val RST = 0x04
    const val PSH = 0x08
    const val ACK = 0x10

    const val TCP_HDR = 20

    fun tcpDataOff(b: ByteArray, t: Int): Int = ((u8(b, t + 12) shr 4) and 0x0f) * 4
    fun tcpSeq(b: ByteArray, t: Int): Int = u32(b, t + 4)
    fun tcpAck(b: ByteArray, t: Int): Int = u32(b, t + 8)
    fun tcpFlags(b: ByteArray, t: Int): Int = u8(b, t + 13)
    fun tcpSrcPort(b: ByteArray, t: Int): Int = u16(b, t)
    fun tcpDstPort(b: ByteArray, t: Int): Int = u16(b, t + 2)

    /** Diferencia de seq con wrap de 32 bits. */
    fun seqDiff(a: Int, b: Int): Int = a - b
}