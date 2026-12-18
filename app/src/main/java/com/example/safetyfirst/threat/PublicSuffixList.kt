package com.example.safetyfirst.threat

import java.io.InputStream

/**
 * Finds the registrable domain (eTLD+1) of a host using the Public Suffix List.
 *
 *   registrable("a.b.example.co.uk") == "example.co.uk"
 *   registrable("phish.pages.dev")   == "phish.pages.dev"  // pages.dev is a public suffix
 *
 * Mirrors ml/psl.py so the app scores the same thing the model was trained on.
 */
class PublicSuffixList(rules: Sequence<String>) {
    private val exact = HashSet<String>()
    private val wildcards = HashSet<String>()
    private val exceptions = HashSet<String>()

    init {
        for (raw in rules) {
            val r = raw.trim()
            when {
                r.isEmpty() -> Unit
                r.startsWith("!") -> exceptions.add(r.substring(1))
                r.startsWith("*.") -> wildcards.add(r.substring(2))
                else -> exact.add(r)
            }
        }
    }

    private fun suffixLabelCount(labels: List<String>): Int {
        var best = 1 // implicit "*" rule: the TLD alone is a suffix
        for (i in labels.indices) {
            val candidate = labels.subList(i, labels.size).joinToString(".")
            val count = labels.size - i
            if (candidate in exceptions) return count - 1
            if (candidate in exact) best = maxOf(best, count)
            if (i + 1 < labels.size &&
                labels.subList(i + 1, labels.size).joinToString(".") in wildcards
            ) best = maxOf(best, count)
        }
        return best
    }

    /** The registrable domain, or null if [host] is itself a public suffix. */
    fun registrable(host: String): String? {
        val labels = host.split('.')
        val n = suffixLabelCount(labels)
        if (n >= labels.size) return null
        return labels.subList(labels.size - n - 1, labels.size).joinToString(".")
    }

    companion object {
        fun load(input: InputStream): PublicSuffixList =
            input.bufferedReader().useLines { PublicSuffixList(it.toList().asSequence()) }
    }
}
