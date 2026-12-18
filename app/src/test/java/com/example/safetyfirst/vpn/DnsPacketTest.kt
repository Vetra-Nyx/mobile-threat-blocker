package com.example.safetyfirst.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DnsPacketTest {

    /** Builds the IPv4/UDP/DNS packet an app would send to look up [name]. */
    private fun query(name: String, type: Int = 1, id: Int = 0x1234, edns: Boolean = false): ByteArray {
        val qname = name.split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() } + 0.toByte()
        val opt = if (edns) listOf<Byte>(0, 0, 41, 0x10, 0, 0, 0, 0, 0, 0, 0) else emptyList()
        val dns = listOf(
            (id shr 8).toByte(), id.toByte(), 0x01, 0x00,           // id, flags: RD
            0, 1, 0, 0, 0, 0, 0, if (edns) 1 else 0,                // qd=1, an=0, ns=0, ar
        ) + qname + listOf<Byte>(0, type.toByte(), 0, 1) + opt
        val udpLen = 8 + dns.size
        val total = 20 + udpLen
        val ip = byteArrayOf(
            0x45, 0, (total shr 8).toByte(), total.toByte(), 0, 0, 0x40, 0, 64, 17, 0, 0,
            10, 111, 222.toByte(), 1,            // source: our VPN address
            10, 111, 222.toByte(), 2,            // destination: our virtual DNS server
        )
        val udp = byteArrayOf(0xC3.toByte(), 0x50, 0, 53, (udpLen shr 8).toByte(), udpLen.toByte(), 0, 0)
        return ip + udp + dns.toByteArray()
    }

    @Test
    fun parsesQuery() {
        val p = query("Sub.Example.com", type = 28)
        val q = DnsPacket.parse(p, p.size)
        assertNotNull(q)
        assertEquals("sub.example.com", q!!.name)
        assertEquals(28, q.type)
    }

    @Test
    fun ignoresNonDnsPackets() {
        val p = query("example.com")
        val tcp = p.copyOf().also { it[9] = 6 }
        assertNull(DnsPacket.parse(tcp, tcp.size))
        val otherPort = p.copyOf().also { it[23] = 80 }
        assertNull(DnsPacket.parse(otherPort, otherPort.size))
        assertNull(DnsPacket.parse(p, 10))
    }

    @Test
    fun blockedResponseIsNxdomainBackToSender() {
        val p = query("evil.com", id = 0xBEEF, edns = true)
        val r = DnsPacket.blockedResponse(DnsPacket.parse(p, p.size)!!)

        // IP: addresses swapped, valid checksum, length correct
        assertEquals(listOf<Byte>(10, 111, 222.toByte(), 2), r.slice(12..15))
        assertEquals(listOf<Byte>(10, 111, 222.toByte(), 1), r.slice(16..19))
        assertEquals(r.size, DnsPacket.u16(r, 2))
        assertEquals(DnsPacket.ipChecksum(r, 20), DnsPacket.u16(r, 10))
        // UDP: ports swapped
        assertEquals(53, DnsPacket.u16(r, 20))
        assertEquals(0xC350, DnsPacket.u16(r, 22))
        // DNS: same id, response + NXDOMAIN, one question, no other records
        val dns = r.copyOfRange(28, r.size)
        assertEquals(0xBEEF, DnsPacket.u16(dns, 0))
        assertEquals(0x81, dns[2].toInt() and 0xFF)
        assertEquals(3, dns[3].toInt() and 0x0F)
        assertEquals(1, DnsPacket.u16(dns, 4))
        assertEquals(0, DnsPacket.u16(dns, 10)) // EDNS record dropped
        assertEquals(12 + 10 + 4, dns.size)     // header + "\x04evil\x03com\x00" + type/class
    }

    @Test
    fun checksumMatchesKnownValue() {
        // Classic example header from RFC 1071 discussions; checksum should be 0xB861.
        val hdr = intArrayOf(0x45, 0x00, 0x00, 0x73, 0x00, 0x00, 0x40, 0x00, 0x40, 0x11, 0x00, 0x00,
            0xc0, 0xa8, 0x00, 0x01, 0xc0, 0xa8, 0x00, 0xc7).map { it.toByte() }.toByteArray()
        assertEquals(0xB861, DnsPacket.ipChecksum(hdr, 20))
    }
}
