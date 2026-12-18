package com.example.safetyfirst.feeds

/** A free, public threat feed the app downloads directly. No server, no API key. */
data class FeedSource(
    val id: String,
    val name: String,
    val url: String,
    val category: String,
    val description: String,
    val license: String,
) {
    companion object {
        val ALL = listOf(
            FeedSource(
                id = "hagezi_tif",
                name = "HaGeZi Threat Intelligence",
                url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/tif.medium-onlydomains.txt",
                category = "Malware",
                description = "Malware, phishing, scam and C2 domains merged from dozens of feeds (including URLhaus). Updated several times a day.",
                license = "GPL-3.0",
            ),
            FeedSource(
                id = "phishing_army",
                name = "Phishing Army",
                url = "https://phishing.army/download/phishing_army_blocklist.txt",
                category = "Phishing",
                description = "Phishing domains from PhishTank, OpenPhish, PhishStats and others. Updated daily.",
                license = "CC BY-NC 4.0",
            ),
            FeedSource(
                id = "openphish",
                name = "OpenPhish Community",
                url = "https://openphish.com/feed.txt",
                category = "Phishing",
                description = "Live phishing URLs found by OpenPhish. Updated every few hours.",
                license = "OpenPhish community terms",
            ),
        )

        fun byId(id: String) = ALL.firstOrNull { it.id == id }
    }
}

/**
 * Pulls hostnames out of a feed. Handles the formats free feeds use:
 * bare domains, hosts files ("0.0.0.0 evil.com"), URLs and adblock rules ("||evil.com^").
 */
object FeedParser {
    private val HOSTNAME = Regex("^[a-z0-9_]([a-z0-9_-]{0,62}\\.)+[a-z0-9-]{2,63}$")
    private val WHITESPACE = Regex("\\s+")

    fun parseLine(raw: String): String? {
        var s = raw.trim()
        if (s.isEmpty() || s[0] == '#' || s[0] == '!') return null
        s = s.substringBefore('#').trim()
        if (s.startsWith("||")) s = s.removePrefix("||").substringBefore('^')
        if (s.startsWith("0.0.0.0") || s.startsWith("127.0.0.1")) {
            val parts = s.split(WHITESPACE)
            if (parts.size >= 2) s = parts[1]
        }
        if ("://" in s) s = s.substringAfter("://")
        s = s.substringBefore('/').substringBefore('?').substringBefore(':')
        s = s.lowercase().trimEnd('.')
        if (s.startsWith("www.")) s = s.substring(4)
        if (s == "localhost" || !HOSTNAME.matches(s)) return null
        if (s.replace(".", "").all { it.isDigit() }) return null // bare IPv4
        return s
    }

    fun parse(lines: Sequence<String>): Set<String> {
        val out = HashSet<String>()
        for (line in lines) parseLine(line)?.let(out::add)
        return out
    }
}
