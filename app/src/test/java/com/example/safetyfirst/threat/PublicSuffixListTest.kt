package com.example.safetyfirst.threat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class PublicSuffixListTest {
    private val psl = File("src/main/assets/model/public_suffix_list.txt").inputStream()
        .use { PublicSuffixList.load(it) }

    @Test
    fun findsRegistrableDomain() {
        assertEquals("example.com", psl.registrable("www.example.com"))
        assertEquals("example.com", psl.registrable("a.b.c.example.com"))
        assertEquals("example.co.uk", psl.registrable("shop.example.co.uk"))
        assertEquals("googlevideo.com", psl.registrable("rr3---sn-a5mekn6s.googlevideo.com"))
    }

    @Test
    fun sharedHostingSitesAreSeparate() {
        // pages.dev / github.io are on the PSL's private list, so each site is its own domain.
        assertEquals("phish.pages.dev", psl.registrable("login.phish.pages.dev"))
        assertEquals("someone.github.io", psl.registrable("someone.github.io"))
    }

    @Test
    fun wildcardAndExceptionRules() {
        // *.ck is a wildcard rule with an exception for www.ck
        assertEquals("site.anything.ck", psl.registrable("site.anything.ck"))
        assertEquals("www.ck", psl.registrable("www.ck"))
    }

    @Test
    fun suffixAloneHasNoRegistrableDomain() {
        assertNull(psl.registrable("co.uk"))
        assertNull(psl.registrable("com"))
    }
}
