package com.nextbench.app.links

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NextBenchLinksTest {
    @Test
    fun `policy links point at the website's real routes`() {
        assertEquals("https://nextbench.in/terms", PolicyDocument.Terms.url())
        assertEquals("https://nextbench.in/privacy", PolicyDocument.Privacy.url())
        // The website's Transparency page is the data storage policy; /data-storage does not exist.
        assertEquals("https://nextbench.in/transparency", PolicyDocument.DataStorage.url())
        assertEquals("https://nextbench.in/admin", adminPortalUrl())
    }

    @Test
    fun `generated links are trusted`() {
        PolicyDocument.entries.forEach { document ->
            assertTrue(document.url(), isTrustedNextBenchUrl(document.url()))
        }
        assertTrue(isTrustedNextBenchUrl(adminPortalUrl()))
    }

    @Test
    fun `unrelated hosts and unsafe shapes are rejected`() {
        assertFalse(isTrustedNextBenchUrl("https://evil.example/terms"))
        assertFalse(isTrustedNextBenchUrl("http://nextbench.in/terms"))
        assertFalse(isTrustedNextBenchUrl("https://nextbench.in.evil.example/terms"))
        assertFalse(isTrustedNextBenchUrl("https://nextbench.in@evil.example/terms"))
        assertFalse(isTrustedNextBenchUrl("javascript:alert(1)"))
        assertFalse(isTrustedNextBenchUrl(""))
        assertFalse(isTrustedNextBenchUrl("not a url"))
    }

    @Test
    fun `no token or query is ever carried in a portal URL`() {
        assertFalse(isTrustedNextBenchUrl("https://nextbench.in/admin?token=abc"))
        assertFalse(isTrustedNextBenchUrl("https://nextbench.in/admin#id_token=abc"))
    }
}
