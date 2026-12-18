package com.example.safetyfirst.threat

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * A compact set of domains: sorted 64-bit hashes searched with binary search.
 * Uses ~8 bytes per domain, so a 300k-domain feed costs ~2.4 MB of RAM.
 *
 * A listed domain also covers its subdomains: if "evil.com" is listed,
 * "cdn.evil.com" matches too.
 */
class BlocklistIndex private constructor(private val hashes: LongArray) {

    val size: Int get() = hashes.size

    /** The listed domain that [host] falls under, or null. */
    fun match(host: String): String? {
        var d = host
        while (true) {
            if (hashes.binarySearch(hash64(d)) >= 0) return d
            val dot = d.indexOf('.')
            if (dot < 0 || d.indexOf('.', dot + 1) < 0) return null // stop before the bare TLD
            d = d.substring(dot + 1)
        }
    }

    fun writeTo(file: File) {
        val tmp = File(file.path + ".tmp")
        DataOutputStream(tmp.outputStream().buffered()).use { out ->
            out.writeInt(hashes.size)
            for (h in hashes) out.writeLong(h)
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    companion object {
        val EMPTY = BlocklistIndex(LongArray(0))

        fun of(domains: Collection<String>): BlocklistIndex {
            val arr = LongArray(domains.size)
            var i = 0
            for (d in domains) arr[i++] = hash64(d)
            arr.sort()
            // de-duplicate in place
            var n = 0
            for (j in arr.indices) if (j == 0 || arr[j] != arr[j - 1]) arr[n++] = arr[j]
            return BlocklistIndex(arr.copyOf(n))
        }

        fun readFrom(file: File): BlocklistIndex =
            DataInputStream(file.inputStream().buffered()).use { input ->
                val n = input.readInt()
                BlocklistIndex(LongArray(n) { input.readLong() })
            }

        fun hash64(s: String): Long {
            var h = -0x340d631b7bdddcdbL // FNV-1a 64 offset basis 0xcbf29ce484222325
            for (c in s) {
                h = h xor (c.code.toLong() and 0xFF)
                h *= 0x100000001b3L
            }
            return h
        }
    }
}
