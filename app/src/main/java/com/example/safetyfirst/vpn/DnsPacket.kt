package com.example.safetyfirst.vpn

/**
 * Minimal IPv4 + UDP + DNS handling for the local DNS filter.
 *
 * The VPN hands us raw IP packets. We only care about UDP packets sent to port 53
 * (DNS). For each one we read the domain being looked up, and then either forward
 * the DNS payload to a real resolver or answer it ourselves with "no such domain".
 */
object DnsPacket {

    /** A DNS query pulled out of an IPv4/UDP packet. */
    class Query(
        val packet: ByteArray,
        val ipHeaderLength: Int,
        val name: String,
        val type: Int,
    ) {
        /** The DNS message (everything after the IP and UDP headers). */
        val payload: ByteArray get() = packet.copyOfRange(ipHeaderLength + 8, udpEnd)
        private val udpEnd: Int get() = ipHeaderLength + u16(packet, ipHeaderLength + 4)
    }

    /** Returns the query if [packet] is an IPv4 UDP DNS query, else null. */
    fun parse(packet: ByteArray, length: Int): Query? {
        if (length < 20 || (packet[0].toInt() ushr 4) != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8 + 12) return null
        if (packet[9].toInt() != 17) return null // not UDP
        if (u16(packet, ihl + 2) != 53) return null
        val udpLen = u16(packet, ihl + 4)
        if (udpLen < 8 + 12 || ihl + udpLen > length) return null

        val dns = ihl + 8
        val flags = u16(packet, dns + 2)
        if (flags and 0x8000 != 0) return null // a response, not a query
        if (u16(packet, dns + 4) < 1) return null // no question

        // Question name: length-prefixed labels ending in a zero byte.
        val sb = StringBuilder()
        var p = dns + 12
        val end = ihl + udpLen
        while (true) {
            if (p >= end) return null
            val len = packet[p].toInt() and 0xFF
            if (len == 0) { p++; break }
            if (len and 0xC0 != 0 || p + 1 + len > end) return null // compression isn't valid here
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 1..len) sb.append((packet[p + i].toInt() and 0xFF).toChar())
            p += 1 + len
            if (sb.length > 253) return null
        }
        if (p + 4 > end) return null
        val type = u16(packet, p)
        return Query(packet.copyOf(length), ihl, sb.toString().lowercase(), type)
    }

    /**
     * Builds a "no such domain" (NXDOMAIN) answer to [query] so the app trying to
     * reach a blocked site fails immediately instead of waiting for a timeout.
     */
    fun blockedResponse(query: Query): ByteArray {
        val q = query.payload
        // Keep the header and the question section; drop any additional records (e.g. EDNS).
        var p = 12
        while (q[p].toInt() != 0) p += 1 + (q[p].toInt() and 0xFF)
        val questionEnd = p + 1 + 4
        val out = q.copyOf(questionEnd)
        val rd = q[2].toInt() and 0x01
        out[2] = (0x80 or rd).toByte()     // QR=1 (response), copy RD
        out[3] = (0x80 or 3).toByte()      // RA=1, RCODE=3 (NXDOMAIN)
        out[4] = 0; out[5] = 1             // QDCOUNT = 1
        for (i in 6..11) out[i] = 0        // no answer/authority/additional records
        return wrapResponse(query, out)
    }

    /** Wraps a DNS reply in IPv4/UDP headers addressed back to whoever asked. */
    fun wrapResponse(query: Query, dns: ByteArray): ByteArray {
        val req = query.packet
        val ihl = 20
        val total = ihl + 8 + dns.size
        val out = ByteArray(total)
        out[0] = 0x45                       // IPv4, 20-byte header
        put16(out, 2, total)
        put16(out, 4, 0)                    // identification
        out[6] = 0x40                       // don't fragment
        out[8] = 64                         // TTL
        out[9] = 17                         // UDP
        System.arraycopy(req, 16, out, 12, 4) // source = the DNS address they asked
        System.arraycopy(req, 12, out, 16, 4) // destination = the asking app
        put16(out, 10, ipChecksum(out, ihl))
        // UDP header: swap ports; a zero checksum means "not computed", which IPv4 allows.
        put16(out, ihl, u16(req, query.ipHeaderLength + 2))
        put16(out, ihl + 2, u16(req, query.ipHeaderLength))
        put16(out, ihl + 4, 8 + dns.size)
        put16(out, ihl + 6, 0)
        System.arraycopy(dns, 0, out, ihl + 8, dns.size)
        return out
    }

    fun ipChecksum(buf: ByteArray, headerLength: Int): Int {
        var sum = 0L
        var i = 0
        while (i < headerLength) {
            if (i != 10) sum += u16(buf, i) // skip the checksum field itself
            i += 2
        }
        while (sum ushr 16 != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    fun u16(b: ByteArray, off: Int) = ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun put16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v ushr 8).toByte()
        b[off + 1] = v.toByte()
    }
}
