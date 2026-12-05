package app.pwhs.universalinstaller.presentation.install.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.core.domain.model.CommunityTrustProDetails
import app.pwhs.core.network.CommunityTrustService
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.domain.trust.ApkTrustIntelStore
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors
import kotlinx.coroutines.launch
import java.util.Locale

private data class VoteOption(
    val voteType: String,
    val labelRes: Int,
    val icon: ImageVector,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommunityProBreakdownGrid(
    details: CommunityTrustProDetails,
    modifier: Modifier = Modifier,
) {
    val extendedColors = LocalExtendedColors.current
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BreakdownPill(
            text = stringResource(R.string.trust_breakdown_safe_votes, details.safeVotes),
            color = extendedColors.success,
        )
        BreakdownPill(
            text = stringResource(R.string.trust_breakdown_install_fails, details.installFailCount),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BreakdownPill(
            text = stringResource(R.string.trust_breakdown_hidden_ads, details.flags.hiddenAds),
            color = extendedColors.warning,
        )
        BreakdownPill(
            text = stringResource(R.string.trust_breakdown_fake_mod, details.flags.fakeMod),
            color = extendedColors.warning,
        )
        BreakdownPill(
            text = stringResource(R.string.trust_breakdown_crash, details.flags.crash),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BreakdownPill(
            text = stringResource(R.string.trust_breakdown_malware, details.flags.malware),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun BreakdownPill(
    text: String,
    color: androidx.compose.ui.graphics.Color,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommunityVoteAndShareRow(
    sha256: String,
    packageName: String,
    appLabel: String,
    shareUrl: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val submittedVotes by ApkTrustIntelStore.submittedVotes.collectAsState()
    val normalizedSha = remember(sha256) { sha256.trim().lowercase(Locale.US) }
    val selectedVote = submittedVotes[normalizedSha]
    var isSubmitting by remember { mutableStateOf(false) }

    val successToast = stringResource(R.string.trust_vote_submitted_toast)
    val failedToast = stringResource(R.string.trust_vote_failed_toast)

    val voteOptions = remember {
        listOf(
            VoteOption(CommunityTrustService.VOTE_SAFE, R.string.trust_vote_safe, Icons.Rounded.ThumbUp),
            VoteOption(CommunityTrustService.VOTE_HIDDEN_ADS, R.string.trust_vote_hidden_ads, Icons.Rounded.VisibilityOff),
            VoteOption(CommunityTrustService.VOTE_FAKE_MOD, R.string.trust_vote_fake_mod, Icons.Rounded.Warning),
            VoteOption(CommunityTrustService.VOTE_CRASH, R.string.trust_vote_crash, Icons.Rounded.BugReport),
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (normalizedSha.isNotBlank()) {
            Text(
                text = stringResource(R.string.trust_vote_prompt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                voteOptions.forEach { option ->
                    val isSelected = selectedVote == option.voteType
                    FilterChip(
                        selected = isSelected,
                        enabled = !isSubmitting,
                        onClick = {
                            if (isSubmitting || isSelected) return@FilterChip
                            isSubmitting = true
                            scope.launch {
                                val res = ApkTrustIntelStore.submitVote(
                                    context = context,
                                    sha256 = normalizedSha,
                                    packageName = packageName,
                                    voteType = option.voteType,
                                )
                                isSubmitting = false
                                val msg = if (res.isSuccess) successToast else failedToast
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        label = {
                            Text(
                                text = stringResource(option.labelRes),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.Check else option.icon,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        },
                    )
                }
            }
        }

        val resolvedShareUrl = TrustDoctorServiceProvider.resolveShareReportUrl(normalizedSha, shareUrl)
        if (resolvedShareUrl.isNotBlank()) {
            FilledTonalButton(
                onClick = {
                    TrustDoctorServiceProvider.shareSecurityReport(
                        context = context,
                        appLabel = appLabel.ifBlank { packageName },
                        sha256 = normalizedSha,
                        shareUrl = shareUrl,
                    )
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.trust_share_report_btn),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
