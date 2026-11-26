package com.nextbench.app.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nextbench.data.firebase.AdminAccessRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * State for the in-app admin portal entry point.
 *
 * The portal itself stays the website. Android only verifies that this account really is an admin
 * (through the signed `admin` claim) and then hands the user to the website, which applies its own
 * `requireAdmin` gate and `firestore.rules`. Nothing about moderation is reimplemented here.
 */
data class AdminPortalUiState(
    val isChecking: Boolean = true,
    val isAdmin: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class AdminPortalViewModel @Inject constructor(
    private val repository: AdminAccessRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AdminPortalUiState())
    val state: StateFlow<AdminPortalUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        verify()
    }

    /** Re-checks the claim, e.g. after the user signs in with an admin account. */
    fun verify() {
        job?.cancel()
        _state.value = AdminPortalUiState(isChecking = true)
        job = viewModelScope.launch {
            repository.hasAdminAccess().fold(
                onSuccess = { isAdmin ->
                    _state.value = AdminPortalUiState(
                        isChecking = false,
                        isAdmin = isAdmin,
                        error = if (isAdmin) null else AdminPortalDeniedMessage,
                    )
                },
                onFailure = { error ->
                    _state.value = AdminPortalUiState(
                        isChecking = false,
                        error = error.adminPortalMessage(),
                    )
                },
            )
        }
    }
}

internal const val AdminPortalDeniedMessage =
    "This account does not have admin access. Admin tools are limited to NextBench moderators."

internal const val AdminPortalUnavailableMessage =
    "We couldn't verify admin access. Check your connection and try again."

/** Copy for a failed admin check. Never surfaces raw Firebase codes or account details. */
internal fun Throwable.adminPortalMessage(): String {
    val raw = message.orEmpty()
    return when {
        raw.contains("not configured", ignoreCase = true) ->
            "Firebase is not configured for this build. Add google-services.json to use admin tools."
        raw.contains("network", ignoreCase = true) || raw.contains("UNAVAILABLE", ignoreCase = true) ->
            "No internet connection. Check your network and try again."
        raw.contains("Sign in", ignoreCase = true) || raw.contains("UNAUTHENTICATED", ignoreCase = true) ->
            "Sign in to open the admin portal."
        else -> AdminPortalUnavailableMessage
    }
}
