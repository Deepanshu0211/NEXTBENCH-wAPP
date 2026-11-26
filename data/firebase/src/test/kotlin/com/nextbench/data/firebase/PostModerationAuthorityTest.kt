package com.nextbench.data.firebase

import com.nextbench.data.model.UserData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The client must never be the authority for approving user-generated content.
 *
 * These tests pin the two properties that make that true on the app side:
 *
 *  1. The `submitPost` payload carries no `status` (and no author identity): the backend decides the
 *     stored status, so a modified bundle has nothing to tamper with.
 *  2. The direct-write document used only when `submitPost` is not deployed always says `pending`,
 *     even for clean text-only content, so it can never publish unmoderated content itself.
 *
 * The server side is pinned by `functions/test/postPayload.test.js` and by the Firestore rules
 * (which now reject a client-written `approved`).
 */
class PostModerationAuthorityTest {
    private val user = UserData(
        uid = "student-1",
        name = "Maya Singh",
        school = "Next School",
        city = "Lucknow",
        profilePicture = "https://cdn/avatar.jpg",
        anonymousPersonaName = "Late Night Notes",
        verified = true,
    )

    private val cleanDraft = NewPostDraft(
        type = PostType.Notes.raw,
        title = "Exam notes",
        content = "A concise guide",
        privacy = PostPrivacy.Public.raw,
        anonymous = false,
    )

    @Test
    fun `submission payload lets the backend own status and identity`() {
        val payload = postSubmissionPayload(
            user = user,
            draft = cleanDraft.copy(title = "porn"),
            uploads = emptyList(),
        )

        assertFalse("status must never be sent by the client", payload.containsKey("status"))
        assertFalse(payload.containsKey("authorId"))
        assertFalse(payload.containsKey("authorName"))
        assertFalse(payload.containsKey("moderationFlagged"))
        assertEquals("porn", payload["title"])
    }

    @Test
    fun `direct write is always pending even for clean text without media`() {
        val payload = newPostPayload(user = user, draft = cleanDraft, uploads = emptyList())

        assertEquals(PostStatusPending, payload["status"])
        assertEquals("attacker cannot pre-approve", PostStatusPending, payload["status"])
    }

    @Test
    fun `direct write stays pending with media`() {
        val payload = newPostPayload(
            user = user,
            draft = cleanDraft,
            uploads = listOf(CloudinaryResult("https://cdn/notes.jpg", "posts/notes", 1200, 900, "jpg")),
        )

        assertEquals(PostStatusPending, payload["status"])
    }

    @Test
    fun `anonymous submission still supplies the configured persona`() {
        val payload = postSubmissionPayload(
            user = user,
            draft = cleanDraft.copy(type = PostType.Confession.raw, anonymous = true),
            uploads = emptyList(),
        )

        assertEquals(true, payload["isAnonymous"])
        assertEquals("Late Night Notes", payload["personaName"])
        assertFalse(payload.containsKey("authorName"))
    }

    @Test
    fun `unavailable callable is the only failure that switches to a direct write`() {
        assertTrue(isMissingFunctionFailure(IllegalStateException("NOT_FOUND")))
        assertTrue(isMissingFunctionFailure(IllegalStateException("Function submitPost not deployed")))
        assertFalse(isMissingFunctionFailure(IllegalStateException("PERMISSION_DENIED")))
        assertFalse(isMissingFunctionFailure(IllegalStateException("UNAUTHENTICATED")))
        assertFalse(isMissingFunctionFailure(IllegalStateException("UNAVAILABLE: network error")))
    }
}
