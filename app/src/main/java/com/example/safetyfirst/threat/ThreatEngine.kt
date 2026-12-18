package com.example.safetyfirst.threat

import android.content.Context
import android.util.Log
import com.example.safetyfirst.feeds.FeedSource
import com.example.safetyfirst.ui.AppPrefs

enum class Action { ALLOW, WARN, BLOCK }

enum class AiMode { OFF, ALERT, BLOCK_HIGH }

data class Verdict(
    val action: Action,
    /** Human-readable category, e.g. "Malware", "Phishing", "Suspicious (AI)". */
    val category: String,
    /** Where the decision came from, e.g. a feed name or "On-device AI". */
    val source: String,
    /** The domain that actually matched (may be a parent of the queried host). */
    val matched: String,
    /** AI risk score 0..1, when the model was used. */
    val score: Double? = null,
) {
    companion object {
        fun allow(host: String, source: String = "") = Verdict(Action.ALLOW, "Safe", source, host)
    }
}

/**
 * Decides what to do with each DNS lookup, in this order:
 *   1. Your allowlist always wins.
 *   2. Threat feeds: a listed domain (or any parent of it) is blocked.
 *   3. On-device AI: scores the registrable domain of anything not on a list,
 *      skipping the top 20k sites, which it is never allowed to flag.
 */
object ThreatEngine {
    private const val TAG = "ThreatEngine"
    const val AI_SOURCE = "On-device AI"

    @Volatile private var psl: PublicSuffixList? = null
    @Volatile private var model: DomainModel? = null
    @Volatile private var trusted: Set<String> = emptySet()
    @Volatile private var feeds: Map<String, BlocklistIndex> = emptyMap()
    @Volatile private var allowlist: Set<String> = emptySet()
    @Volatile var aiMode: AiMode = AiMode.BLOCK_HIGH

    // Model results per registrable domain; most lookups repeat, so this saves work.
    private val aiCache = object : LinkedHashMap<String, DomainModel.Level>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DomainModel.Level>) = size > 4096
    }

    /** Loads the bundled model files once. Safe to call repeatedly. */
    @Synchronized
    fun init(context: Context) {
        if (model != null) return
        val assets = context.applicationContext.assets
        try {
            psl = assets.open("model/public_suffix_list.txt").use { PublicSuffixList.load(it) }
            trusted = assets.open("model/trusted_domains.txt").bufferedReader().useLines { it.toHashSet() }
            model = assets.open("model/domain_model.bin").use { DomainModel.load(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load AI model; feeds still work", e)
        }
        reloadSettings(context)
    }

    fun reloadSettings(context: Context) {
        allowlist = AppPrefs.getAllowlist(context)
        aiMode = AppPrefs.getAiMode(context)
        synchronized(aiCache) { aiCache.clear() }
    }

    fun setFeeds(indexes: Map<String, BlocklistIndex>) {
        feeds = indexes
    }

    val feedDomainCount: Int get() = feeds.values.sumOf { it.size }

    fun evaluate(rawHost: String): Verdict {
        val host = rawHost.lowercase().trimEnd('.')
        if (!host.contains('.') || isLocal(host)) return Verdict.allow(host)

        matchParent(host, allowlist)?.let { return Verdict.allow(host, "Your allowlist") }

        for ((id, index) in feeds) {
            val hit = index.match(host) ?: continue
            val src = FeedSource.byId(id)
            return Verdict(Action.BLOCK, src?.category ?: "Threat", src?.name ?: id, hit)
        }

        if (aiMode == AiMode.OFF) return Verdict.allow(host)
        val m = model ?: return Verdict.allow(host)
        val reg = psl?.registrable(host) ?: return Verdict.allow(host)
        if (reg in trusted) return Verdict.allow(host)

        val level = synchronized(aiCache) { aiCache[reg] } ?: m.classify(reg).also {
            synchronized(aiCache) { aiCache[reg] = it }
        }
        val action = when (level) {
            DomainModel.Level.LOW -> return Verdict.allow(host)
            DomainModel.Level.MEDIUM -> Action.WARN
            DomainModel.Level.HIGH -> if (aiMode == AiMode.BLOCK_HIGH) Action.BLOCK else Action.WARN
        }
        return Verdict(action, "Suspicious (AI)", AI_SOURCE, reg, m.score(reg))
    }

    /** Plain-language hints about why a domain looks risky, for the threat log. */
    fun explain(domain: String): List<String> {
        val d = DomainFeatures.normalize(domain)
        val reasons = mutableListOf<String>()
        val tld = d.substringAfterLast('.')
        if (tld in setOf("xyz", "top", "tk", "gq", "ml", "cf", "ga", "sbs", "cfd", "icu", "rest", "zip", "mov"))
            reasons += "Uses .$tld, an ending that is cheap and popular with scammers"
        val bait = listOf("login", "verify", "secure", "account", "update", "billing", "confirm", "wallet", "support")
            .filter { it in d }
        if (bait.isNotEmpty()) reasons += "Contains bait words: ${bait.joinToString()}"
        if ("xn--" in d) reasons += "Uses look-alike international characters (punycode)"
        if (d.count { it == '-' } >= 3) reasons += "Has many hyphens"
        if (d.count { it.isDigit() } >= 5) reasons += "Has many digits"
        if (DomainFeatures.entropy(d.replace(".", "")) > 3.8) reasons += "Looks randomly generated"
        return reasons
    }

    private fun matchParent(host: String, set: Set<String>): String? {
        if (set.isEmpty()) return null
        var d = host
        while (true) {
            if (d in set) return d
            val dot = d.indexOf('.')
            if (dot < 0) return null
            d = d.substring(dot + 1)
        }
    }

    private fun isLocal(host: String) =
        host.endsWith(".local") || host.endsWith(".arpa") || host.endsWith(".lan") ||
            host.endsWith(".internal") || host.endsWith(".localdomain") || host == "localhost"
}
