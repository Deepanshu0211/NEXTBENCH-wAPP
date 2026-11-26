package com.nextbench.data.firebase

import com.google.firebase.auth.FirebaseAuth
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/**
 * Trusted admin-authorization check for the in-app admin portal entry point.
 *
 * The website protects `/admin` with `ProtectedRoute requireAdmin` on `userData.isAdmin`, but the
 * backend boundary is the `admin` **custom claim**: `firestore.rules` defines
 * `isAdmin() { request.auth.token.admin == true; }` and every moderation read/update is gated on it.
 * A Firestore profile field is therefore not sufficient evidence for the client to decide, because
 * it describes presentation state while the claim describes actual authority.
 *
 * This repository reads the claim from a forced ID-token refresh, which the Firebase Auth backend
 * signs. The client cannot fabricate it, and the portal it opens is still the website, whose own
 * `requireAdmin` gate and rules apply on top of this check. No token is ever appended to the
 * portal URL.
 */
@Singleton
class AdminAccessRepository @Inject constructor(
    private val authProvider: Provider<FirebaseAuth>,
) {
    private val auth get() = authProvider.get()

    suspend fun hasAdminAccess(): Result<Boolean> = runCatching {
        ensureConfigured()
        val user = auth.currentUser ?: throw AdminAuthenticationException()
        val token = user.getIdToken(true).await()
        isAdminClaim(token.claims)
    }

    private fun ensureConfigured() {
        if (!BuildConfig.FIREBASE_CONFIGURED) throw AdminConfigurationException()
    }
}

/** The custom claim name the deployed rules authorize against. */
internal const val AdminClaimKey = "admin"

/**
 * True only for the boolean `true` claim. A string `"true"`, a numeric `1`, or a missing claim is
 * not admin access, because rules compare strictly (`token.admin == true`).
 */
internal fun isAdminClaim(claims: Map<String, Any?>?): Boolean = claims?.get(AdminClaimKey) == true

internal class AdminAuthenticationException : IllegalStateException(
    "Sign in to open the admin portal.",
)

private class AdminConfigurationException : IllegalStateException(
    "Firebase is not configured for this build. Add app/google-services.json and rebuild.",
)
