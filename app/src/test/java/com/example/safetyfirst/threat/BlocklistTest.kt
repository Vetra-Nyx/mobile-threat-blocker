package com.example.safetyfirst.threat

import com.example.safetyfirst.feeds.FeedParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class BlocklistTest {

    @Test
    fun listedDomainCoversSubdomains() {
        val index = BlocklistIndex.of(listOf("evil.com", "phish.pages.dev"))
        assertEquals("evil.com", index.match("evil.com"))
        assertEquals("evil.com", index.match("a.b.evil.com"))
        assertEquals("phish.pages.dev", index.match("login.phish.pages.dev"))
    }

    @Test
    fun parentsAndLookalikesDoNotMatch() {
        val index = BlocklistIndex.of(listOf("phish.pages.dev", "evil.com"))
        assertNull(index.match("pages.dev"))      // listing a subdomain must not block its parent
        assertNull(index.match("other.pages.dev"))
        assertNull(index.match("notevil.com"))    // suffix of the string, but not a parent domain
        assertNull(index.match("com"))
    }

    @Test
    fun roundTripsThroughDisk() {
        val f = File.createTempFile("idx", ".bin").apply { deleteOnExit() }
        BlocklistIndex.of(listOf("a.com", "b.org", "a.com")).writeTo(f)
        val loaded = BlocklistIndex.readFrom(f)
        assertEquals(2, loaded.size)
        assertEquals("b.org", loaded.match("x.b.org"))
    }

    @Test
    fun parsesEveryFeedFormat() {
        val lines = sequenceOf(
            "# comment",
            "! adblock comment",
            "",
            "plain-domain.com",
            "0.0.0.0 hosts-style.net",
            "127.0.0.1 other-hosts.org # trailing comment",
            "||adblock-style.io^",
            "https://www.url-style.co.uk/path/login.php?x=1",
            "http://with-port.com:8080/",
            "UPPER.Case.COM.",
            "192.168.1.1",
            "localhost",
            "not a domain",
        )
        assertEquals(
            setOf(
                "plain-domain.com", "hosts-style.net", "other-hosts.org", "adblock-style.io",
                "url-style.co.uk", "with-port.com", "upper.case.com",
            ),
            FeedParser.parse(lines),
        )
    }
}
