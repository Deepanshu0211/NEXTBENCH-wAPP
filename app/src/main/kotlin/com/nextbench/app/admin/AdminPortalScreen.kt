package com.nextbench.app.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nextbench.app.links.adminPortalUrl
import com.nextbench.app.links.openTrustedNextBenchUrl
import com.nextbench.core.designsystem.NbButton
import com.nextbench.core.designsystem.NbButtonVariant
import com.nextbench.core.designsystem.NbDimens
import com.nextbench.core.designsystem.NbIcons
import com.nextbench.core.designsystem.NbTheme

/**
 * Entry point to the existing website admin portal.
 *
 * Admin functionality is deliberately not rebuilt in Android: moderation dashboards, report
 * review and verification queues live on the website. This screen only proves authorization
 * (server-signed `admin` claim), explains that the portal opens in the browser, and never places a
 * token or user id in the URL.
 */
@Composable
fun AdminPortalScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AdminPortalViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var openFailed by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NbTheme.colors.surfaceBase)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = NbDimens.space8, vertical = NbDimens.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(NbIcons.Back, contentDescription = "Go back", tint = NbTheme.colors.ink)
            }
            Spacer(Modifier.width(NbDimens.space4))
            Text(
                "Admin portal",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = NbTheme.colors.ink,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = NbDimens.space20, vertical = NbDimens.space16),
            verticalArrangement = Arrangement.spacedBy(NbDimens.space16),
        ) {
            when {
                state.isChecking -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NbDimens.space12),
                ) {
                    CircularProgressIndicator(
                        color = NbTheme.colors.brandTeal,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        "Checking admin access",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NbTheme.colors.inkMuted,
                    )
                }

                state.isAdmin -> {
                    Icon(
                        NbIcons.Shield,
                        contentDescription = null,
                        tint = NbTheme.colors.brandTeal,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        "Moderation happens on the web",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = NbTheme.colors.ink,
                    )
                    Text(
                        "Reports, posts awaiting review, verification queues and org approvals are " +
                            "managed in the NextBench admin panel. It opens in your browser with this " +
                            "account's own sign-in.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NbTheme.colors.inkMuted,
                    )
                    NbButton(
                        text = "Open admin portal",
                        onClick = {
                            openFailed = !openTrustedNextBenchUrl(context, adminPortalUrl())
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (openFailed) {
                        Text(
                            "This device can't open a browser right now. Visit nextbench.in/admin instead.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NbTheme.colors.brandPink,
                        )
                    }
                }

                else -> {
                    Icon(
                        NbIcons.Shield,
                        contentDescription = null,
                        tint = NbTheme.colors.inkMuted,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        "Admin access required",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = NbTheme.colors.ink,
                    )
                    Text(
                        state.error ?: AdminPortalDeniedMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NbTheme.colors.inkMuted,
                    )
                    NbButton(
                        text = "Check again",
                        onClick = viewModel::verify,
                        modifier = Modifier.fillMaxWidth(),
                        variant = NbButtonVariant.Ghost,
                    )
                }
            }
        }
    }
}
