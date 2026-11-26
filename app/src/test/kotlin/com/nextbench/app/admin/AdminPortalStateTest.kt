package com.nextbench.app.admin

import org.junit.Assert.assertEquals
import org.junit.Test

class AdminPortalStateTest {
    @Test
    fun `state starts checking and never offers the portal while checking`() {
        val state = AdminPortalUiState()

        assertEquals(true, state.isChecking)
        assertEquals(false, state.isAdmin)
    }

    @Test
    fun `network failures get actionable copy instead of raw codes`() {
        assertEquals(
            "No internet connection. Check your network and try again.",
            IllegalStateException("UNAVAILABLE: network error").adminPortalMessage(),
        )
    }

    @Test
    fun `signed out and unconfigured states are explained`() {
        assertEquals(
            "Sign in to open the admin portal.",
            IllegalStateException("Sign in to open the admin portal.").adminPortalMessage(),
        )
        assertEquals(
            "Firebase is not configured for this build. Add google-services.json to use admin tools.",
            IllegalStateException("Firebase is not configured for this build.").adminPortalMessage(),
        )
    }

    @Test
    fun `unknown failures use the generic verification message`() {
        assertEquals(
            AdminPortalUnavailableMessage,
            IllegalStateException("something unexpected").adminPortalMessage(),
        )
    }
}
