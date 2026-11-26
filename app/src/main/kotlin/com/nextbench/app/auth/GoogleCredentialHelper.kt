package com.nextbench.app.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.nextbench.app.BuildConfig

/**
 * Google identity through the platform credential picker.
 *
 * The picker has two distinct modes and using the wrong one is why accounts could not be detected:
 *
 * 1. `filterByAuthorizedAccounts = true` lists the accounts this app already signed in with. This
 *    is the fast, reliable path for returning users and it is what the Credential Manager docs
 *    recommend trying first.
 * 2. If that list is empty (first-time sign-in, new device, or a consent state Google no longer
 *    holds) the platform throws [NoCredentialException]. Fall back to
 *    `filterByAuthorizedAccounts = false`, which lists every Google account on the device so a new
 *    user can still sign in.
 *
 * A single option cannot cover both cases: with the filter enabled, a new user sees "no accounts";
 * with it disabled, returning users lose the quick picker. Automatic selection is always disabled
 * so the user deliberately chooses the account rather than being silently signed into whichever
 * account Google picks.
 *
 * Cancellation is deliberately not caught here — [com.nextbench.app.auth.AuthScreen] treats
 * dismissing the picker as "not an error". Other failures propagate with their original type so the
 * screen can map them to actionable copy.
 */
class GoogleCredentialHelper(
    private val credentialManager: CredentialManager,
) {
    suspend fun getIdToken(context: Context): String {
        require(BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) {
            "Google sign-in is not configured for this build."
        }
        return try {
            requestIdToken(context, filterByAuthorizedAccounts = true)
        } catch (_: NoCredentialException) {
            // No previously authorized account: show the full device account picker.
            requestIdToken(context, filterByAuthorizedAccounts = false)
        }
    }

    private suspend fun requestIdToken(context: Context, filterByAuthorizedAccounts: Boolean): String {
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setFilterByAuthorizedAccounts(filterByAuthorizedAccounts)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        val credential = credentialManager.getCredential(context, request).credential
        require(
            credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
        ) {
            "Choose a Google account to continue."
        }
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }
}
