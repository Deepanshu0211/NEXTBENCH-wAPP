package com.nextbench.data.firebase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFallbackContractTest {
    @Test
    fun `request matches the website callable shape`() {
        val request = searchRequest(query = "  Physics  ", school = "Next School", city = "")

        assertEquals("Physics", request["query"])
        assertEquals(false, request["suggestions"])
        assertEquals("Next School", request["school"])
        assertNull(request["city"])
    }

    @Test
    fun `blank query requests discovery suggestions`() {
        val request = searchRequest(query = "   ", school = "", city = "Lucknow")

        assertEquals(true, request["suggestions"])
        assertEquals("Lucknow", request["city"])
    }

    @Test
    fun `token uses the longest word prefix the write triggers index`() {
        assertEquals("physics", searchToken("Intro to Physics"))
        assertEquals("akshat", searchToken("Akshat"))
        // The callable searches with the longest token, which is what the write triggers index.
        assertEquals("physics", searchToken("physics"))
        // The indexer caps prefixes at 10 characters, so the query token must be capped too.
        assertEquals("abcdefghij", searchToken("abcdefghijklmnopqrstuvwxyz"))
        assertEquals("", searchToken(" a "))
    }

    @Test
    fun `tokeniser matches the website indexer`() {
        // Punctuation becomes a separator, not part of a word.
        assertEquals("physics", searchToken("intro-to physics/lab"))
        assertEquals("nextbench", searchToken("nextbench,inc."))
        // Diacritics are stripped (NFD), so an accented query matches an unaccented index.
        assertEquals("cafe", searchToken("Café"))
        assertEquals("uber", searchToken("über"))
        // Tokens shorter than two characters are never indexed.
        assertEquals("", searchToken("a b c"))
        // A query that normalises to nothing falls back to the discovery browse path.
        assertEquals("", searchToken("S.E.X"))
    }

    @Test
    fun `missing function falls back to direct reads`() {
        assertTrue(shouldReadDirectly(IllegalStateException("NOT_FOUND")))
        assertTrue(shouldReadDirectly(IllegalStateException("UNIMPLEMENTED")))
        assertTrue(shouldReadDirectly(IllegalStateException("Function searchDiscovery not deployed")))
    }

    @Test
    fun `permission network and configuration failures do not silently switch source`() {
        assertFalse(shouldReadDirectly(IllegalStateException("PERMISSION_DENIED")))
        assertFalse(shouldReadDirectly(IllegalStateException("UNAVAILABLE: backend unreachable")))
        assertFalse(shouldReadDirectly(IllegalStateException("Firebase is not configured for this build.")))
    }

    @Test
    fun `callable response maps every result bucket`() {
        val results = mapOf<String, Any?>(
            "users" to listOf(
                mapOf("id" to "u1", "name" to "Maya", "school" to "Next School", "verified" to true),
                mapOf("name" to "No id"),
            ),
            "posts" to listOf(mapOf("id" to "p1", "title" to "Notes", "status" to "approved")),
            "products" to listOf(mapOf("id" to "b1", "title" to "Book", "status" to "available")),
            "clubs" to listOf(mapOf("id" to "c1", "name" to "Chess club")),
        ).toSearchResults()

        assertEquals(listOf("u1"), results.people.map { it.uid })
        assertEquals(listOf("p1"), results.posts.map { it.id })
        assertEquals(listOf("b1"), results.listings.map { it.id })
        assertEquals(listOf("c1"), results.clubs.map { it.id })
    }

    @Test
    fun `admin claim is strict about the boolean value`() {
        assertTrue(isAdminClaim(mapOf("admin" to true)))
        assertFalse(isAdminClaim(mapOf("admin" to "true")))
        assertFalse(isAdminClaim(mapOf("admin" to 1)))
        assertFalse(isAdminClaim(mapOf("isAdmin" to true)))
        assertFalse(isAdminClaim(null))
    }
}
