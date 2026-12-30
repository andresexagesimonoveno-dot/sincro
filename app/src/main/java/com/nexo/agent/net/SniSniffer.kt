package com.nexo.agent.net

/**
 * Lee el SNI del ClientHello sin descifrar TLS.
 * Recorre extensiones sobre un buffer con mapa de offsets (soporta
 * segmentos fuera de orden). Tope 8 KB por flujo: más allá, ciego.
 */
class SniSniffer(private val cap: Int = 8192) {

    private inner class Buf(var base: Int) {
        val data = ByteArray(cap)
        val have = BooleanArray(cap)
        var end = 0                       // mayor offset escrito

        fun write(seq: Int, src: ByteArray) {
            val rel = Packet.seqDiff(seq, base)
            if (rel < 0) {
                if (rel <= -cap) {
                    data.fill(0)
                    have.fill(false)
                    end = 0
                    base = seq
                } else {
                    val shift = -rel
                    for (i in minOf(end - 1, cap - shift - 1) downTo 0) {
                        data[i + shift] = data[i]
                        have[i + shift] = have[i]
                    }
                    for (i in 0 until shift) have[i] = false
                    end = minOf(cap, end + shift)
                    base = seq
                }
            }
            val off = Packet.seqDiff(seq, base)
            if (off < 0 || off >= cap) return
            val count = minOf(src.size, cap - off)
            System.arraycopy(src, 0, data, off, count)
            for (i in off until off + count) have[i] = true
            end = maxOf(end, off + count)
        }

        fun contiguous(): Int {
            var i = 0
            while (i < end && i < cap && have[i]) i++
            return i
        }
    }

    private val bufs = HashMap<String, Buf>()
    private val emitted = HashSet<String>()

    @Synchronized
    fun feed(flowKey: String, seq: Int, payload: ByteArray): String? {
        if (flowKey in emitted) return null
        val b = bufs.getOrPut(flowKey) { Buf(seq) }
        b.write(seq, payload)
        val avail = b.contiguous()
        if (avail < 5) return null

        val sni = parse(b.data, avail) ?: return null
        emitted += flowKey
        bufs.remove(flowKey)
        return sni
    }

    @Synchronized
    fun forget(flowKey: String) {
        bufs.remove(flowKey); emitted.remove(flowKey)
    }

    /** Devuelve el SNI si el buffer ya contiene un ClientHello parseable. */
    private fun parse(buf: ByteArray, len: Int): String? {
        // record TLS: type 0x16 (handshake), version, length
        if ((buf[0].toInt() and 0xff) != 0x16) return null
        if (len < 43) return null

        val recLen = Packet.u16(buf, 3)
        val hs = 5                                  // después del header de record
        if (hs + 4 > len) return null
        if ((buf[hs].toInt() and 0xff) != 0x01) return null      // ClientHello

        var p = hs + 4
        // version 2 + random 32
        p += 2 + 32
        if (p + 1 > len) return null
        val sidLen = buf[p].toInt() and 0xff
        p += 1 + sidLen
        if (p + 2 > len) return null
        val ciphLen = Packet.u16(buf, p); p += 2 + ciphLen
        if (p + 1 > len) return null
        val compLen = buf[p].toInt() and 0xff; p += 1 + compLen
        if (p + 2 > len) return null
        val extLen = Packet.u16(buf, p); p += 2
        val end = minOf(p + extLen, len, hs + 4 + recLen)

        while (p + 4 <= end) {
            val type = Packet.u16(buf, p)
            val l = Packet.u16(buf, p + 2)
            p += 4
            if (p + l > end) break
            if (type == 0x0000) {                        // server_name
                if (l < 5) return null
                val listLen = Packet.u16(buf, p)
                val nameType = buf[p + 2].toInt() and 0xff
                val nameLen = Packet.u16(buf, p + 3)
                if (nameType == 0 && p + 5 + nameLen <= end) {
                    return String(buf, p + 5, nameLen, Charsets.UTF_8)
                }
                if (listLen == 0) return null
            }
            p += l
        }
        return null
    }
}