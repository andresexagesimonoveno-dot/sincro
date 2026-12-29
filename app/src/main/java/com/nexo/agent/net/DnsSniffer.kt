package com.nexo.agent.net

/** Extrae nombre y qtype de una consulta DNS. Marca QR si la respuesta ya viene de otro lado. */
object DnsSniffer {
    data class Q(val host: String?, val qtype: String?, val isResponse: Boolean, val id: Int)

    private val TYPES = mapOf(
        1 to "A", 2 to "NS", 5 to "CNAME", 6 to "SOA", 12 to "PTR",
        15 to "MX", 16 to "TXT", 28 to "AAAA", 33 to "SRV", 65 to "HTTPS",
    )

    fun parse(dns: ByteArray, off: Int, len: Int): Q? {
        if (len < 12) return null
        val id = Packet.u16(dns, off)
        val flags = Packet.u16(dns, off + 2)
        val isResponse = (flags and 0x8000) != 0
        val qdCount = Packet.u16(dns, off + 4)
        if (qdCount < 1) return Q(null, null, isResponse, id)

        var p = off + 12
        val end = off + len
        val sb = StringBuilder()
        var guard = 0
        while (p < end && guard++ < 128) {
            val l = dns[p].toInt() and 0xff
            p += 1
            if (l == 0) break
            if ((l and 0xc0) == 0xc0) { p += 1; break }   // puntero de compresión
            if (p + l > end) break
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(dns, p, l, Charsets.UTF_8))
            p += l
        }
        val qtype = if (p + 2 <= end) Packet.u16(dns, p) else null
        return Q(sb.toString().ifEmpty { null }, qtype?.let { TYPES[it] ?: "TYPE$it" }, isResponse, id)
    }
}