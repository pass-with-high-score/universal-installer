package app.pwhs.universalinstaller.presentation.manage.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.core.R as CoreR
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.install.components.SecurityQuotaExhaustedSection
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors

@Composable
internal fun RateLimitStatusBanner(
    status: app.pwhs.core.domain.model.VtStatus,
    isVirusTotalActive: Boolean,
) {
    val extendedColors = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = extendedColors.warning.copy(alpha = 0.12f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Image(
                painter = painterResource(
                    if (isVirusTotalActive) CoreR.drawable.ic_virustotal_logo
                    else CoreR.drawable.ic_virusdetec_logo,
                ),
                contentDescription = null,
                modifier = Modifier.size(40.dp),
            )
            Column {
                Text(
                    text = when (status) {
                        app.pwhs.core.domain.model.VtStatus.NO_API_KEY -> stringResource(R.string.apk_info_vt_no_api_key)
                        app.pwhs.core.domain.model.VtStatus.INVALID_API_KEY -> stringResource(R.string.apk_info_vt_invalid_key)
                        else -> stringResource(R.string.apk_info_vt_desc_rate_limited_default)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = extendedColors.warning,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val dailyLimit = androidx.compose.runtime.remember {
                    app.pwhs.core.network.VirusTotalKeyManager.getAppShieldDailyLimit()
                }
                Text(
                    text = stringResource(R.string.quota_badge_exhausted, dailyLimit, dailyLimit),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ManageScanQuotaFallbackCard(
    hasSavedVtKey: Boolean,
    usingVirusTotal: Boolean,
    onSwitchToVirusTotal: () -> Unit,
    onAddKey: () -> Unit,
    onGetKey: () -> Unit,
    onUpgradeProClick: (() -> Unit)?,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (hasSavedVtKey && !usingVirusTotal) {
            FilledTonalButton(
                onClick = onSwitchToVirusTotal,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                Image(
                    painter = painterResource(CoreR.drawable.ic_virustotal_logo),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.setting_scanner_virustotal_title),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        SecurityQuotaExhaustedSection(
            onAddKey = onAddKey,
            onGetKey = onGetKey,
            onUpgradeProClick = onUpgradeProClick,
        )
    }
}

@Composable
internal fun ScanResultBanner(
    isClean: Boolean,
    title: String,
    desc: String,
) {
    val extendedColors = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isClean) {
            extendedColors.success.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isClean) {
                extendedColors.success.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(
                    if (isClean) CoreR.drawable.ic_shield_safe
                    else CoreR.drawable.ic_shield_danger,
                ),
                contentDescription = null,
                modifier = Modifier.size(44.dp),
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isClean) extendedColors.success else MaterialTheme.colorScheme.error,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
