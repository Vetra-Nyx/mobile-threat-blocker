package com.example.safetyfirst.threat

import kotlin.math.ln
import kotlin.math.min

/**
 * Turns a domain into the hashed feature indices the model was trained on.
 *
 * This must stay identical to ml/features.py. If you change anything here,
 * bump FEATURE_VERSION in both files and retrain. DomainModelParityTest checks
 * this file against a fixture that the training script writes.
 */
object DomainFeatures {
    const val FEATURE_VERSION = 1
    const val NUM_BUCKETS = 1 shl 18
    private val NGRAM_SIZES = intArrayOf(3, 4, 5)

    fun normalize(domain: String): String {
        var d = domain.trim().lowercase().trimEnd('.')
        if (d.startsWith("www.")) d = d.substring(4)
        return d
    }

    fun tokens(domain: String): List<String> {
        val d = normalize(domain)
        val out = ArrayList<String>(3 * d.length + 8)
        val padded = "^$d$"
        for (n in NGRAM_SIZES) {
            for (i in 0..padded.length - n) out.add("g:" + padded.substring(i, i + n))
        }
        val labels = d.split('.')
        out.add("tld:" + labels.last())
        out.add("nl:" + min(labels.size, 6))
        out.add("len:" + min(d.length / 5, 15))
        out.add("dig:" + min(d.count { it in '0'..'9' }, 8))
        out.add("hyp:" + min(d.count { it == '-' }, 5))
        out.add("ent:" + min((entropy(d.replace(".", "")) * 2).toInt(), 10))
        return out
    }

    /** Sorted, de-duplicated feature indices; each present feature has value 1. */
    fun indices(domain: String): IntArray =
        tokens(domain).map { bucket(it) }.distinct().sorted().toIntArray()

    private fun bucket(token: String): Int =
        ((fnv1a32(token.toByteArray(Charsets.UTF_8)).toLong() and 0xFFFFFFFFL) % NUM_BUCKETS).toInt()

    fun fnv1a32(data: ByteArray): Int {
        var h = 0x811C9DC5.toInt()
        for (b in data) {
            h = h xor (b.toInt() and 0xFF)
            h *= 0x01000193
        }
        return h
    }

    /** Shannon entropy in bits, summed in first-seen order to match Python. */
    fun entropy(s: String): Double {
        if (s.isEmpty()) return 0.0
        val counts = LinkedHashMap<Char, Int>()
        for (c in s) counts[c] = (counts[c] ?: 0) + 1
        val n = s.length.toDouble()
        var total = 0.0
        for (k in counts.values) {
            val p = k / n
            total += p * ln(p)
        }
        return -total / ln(2.0)
    }
}
