package app.pwhs.tv.presentation.receive.components

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Security
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.util.AndroidVersionUtil
import app.pwhs.tv.R
import app.pwhs.tv.formatSize
import app.pwhs.tv.presentation.install.TvVirusTotalCard

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ApkOverviewPane(
    name: String,
    pkg: String,
    version: String,
    size: Long,
    minSdk: Int,
    targetSdk: Int,
    versionCode: Long = 0L,
    installedVersion: String? = null,
    installedVersionCode: Long? = null,
    isBundle: Boolean,
    isInstalling: Boolean,
    hasDelete: Boolean,
    icon: ImageBitmap?,
    installFocus: FocusRequester,
    onInstall: () -> Unit,
    onShowPermissions: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    vtResult: VtResult? = null,
    onUploadAndScanVt: () -> Unit = {},
    onRetryVt: () -> Unit = {},
    reportMd5: String = "",
    reportSampleUri: Uri? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val isUpdate = installedVersionCode != null && versionCode > installedVersionCode
    val isDowngrade = installedVersionCode != null && versionCode < installedVersionCode
    val isSame = installedVersionCode != null && versionCode == installedVersionCode

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(28.dp)
    ) {
        // Header: App Icon (72dp) + Name & Package + Split tag
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
            } else {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "APK",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Spacer(Modifier.width(20.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isBundle) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                "SPLIT BUNDLE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    if (isDowngrade) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.found_chip_older),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    } else if (isUpdate) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.found_chip_update),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    } else if (isSame) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.found_chip_installed),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (installedVersionCode == null && pkg.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.found_chip_new),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (pkg.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = pkg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // Metadata cards: 2x2 balanced grid with API chip badges
        val minVer = getAndroidVersion(minSdk)
        val targetVer = getAndroidVersion(targetSdk)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailMetaItem(
                    label = stringResource(R.string.tv_details_version),
                    value = version,
                    modifier = Modifier.weight(1f)
                )
                DetailMetaItem(
                    label = stringResource(R.string.tv_details_size),
                    value = formatSize(context, size),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailMetaItem(
                    label = stringResource(R.string.tv_details_min_sdk),
                    value = if (minSdk > 0) (if (minVer != null) "Android $minVer+" else "API $minSdk") else "—",
                    subValue = if (minSdk > 0 && minVer != null) "API $minSdk" else null,
                    modifier = Modifier.weight(1f)
                )
                DetailMetaItem(
                    label = stringResource(R.string.tv_details_target_sdk),
                    value = if (targetSdk > 0) (if (targetVer != null) "Android $targetVer" else "API $targetSdk") else "—",
                    subValue = if (targetSdk > 0 && targetVer != null) "API $targetSdk" else null,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (minSdk > 0 && minSdk > android.os.Build.VERSION.SDK_INT) {
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.tv_min_sdk_incompatible_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = stringResource(
                            R.string.tv_min_sdk_incompatible_desc,
                            app.pwhs.core.util.AndroidVersionUtil.formatAndroidVersionWithApi(minSdk),
                            app.pwhs.core.util.AndroidVersionUtil.formatAndroidVersionWithApi(android.os.Build.VERSION.SDK_INT),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        installedVersion?.let { installed ->
            val statusText = when {
                isDowngrade -> stringResource(R.string.tv_details_status_downgrade, installed)
                isUpdate -> stringResource(R.string.tv_details_status_update, installed)
                isSame -> stringResource(R.string.tv_details_status_same, installed)
                else -> stringResource(R.string.tv_details_status_update, installed)
            }
            val statusColor = if (isDowngrade) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isDowngrade) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = statusColor
                )
            }
        }

        if (vtResult != null) {
            Spacer(Modifier.height(10.dp))
            TvVirusTotalCard(
                vtResult = vtResult,
                onUploadAndScan = onUploadAndScanVt,
                onRetry = onRetryVt,
                reportMd5 = reportMd5,
                reportFileSize = size,
                reportSampleUri = reportSampleUri,
                reportVersionName = version,
                reportVersionCode = versionCode,
            )
        }

        Spacer(Modifier.height(20.dp))

        // Action Buttons: Install, Details & Close on main row, Delete APK below
        val btnShape = RoundedCornerShape(14.dp)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onInstall,
                scale = app.pwhs.tv.TvButtonNoScale,
                modifier = Modifier
                    .weight(1.3f)
                    .height(48.dp)
                    .clip(btnShape)
                    .focusRequester(installFocus),
                shape = ButtonDefaults.shape(btnShape),
                colors = ButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    focusedContentColor = MaterialTheme.colorScheme.inverseOnSurface
                )
            ) {
                Text(
                    text = if (isInstalling) stringResource(R.string.tv_receive_installing_plain)
                    else stringResource(R.string.tv_receive_install),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onShowPermissions,
                scale = app.pwhs.tv.TvButtonNoScale,
                modifier = Modifier
                    .weight(1.1f)
                    .height(48.dp)
                    .clip(btnShape),
                shape = ButtonDefaults.shape(btnShape),
                colors = ButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    focusedContentColor = MaterialTheme.colorScheme.inverseOnSurface
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.tv_details_action_permissions),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Button(
                onClick = onDismiss,
                scale = app.pwhs.tv.TvButtonNoScale,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(btnShape),
                shape = ButtonDefaults.shape(btnShape),
                colors = ButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    focusedContentColor = MaterialTheme.colorScheme.inverseOnSurface
                )
            ) {
                Text(
                    stringResource(R.string.tv_manage_action_close),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (hasDelete) {
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onDelete,
                scale = app.pwhs.tv.TvButtonNoScale,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(btnShape),
                shape = ButtonDefaults.shape(btnShape),
                colors = ButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    focusedContainerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.error,
                    focusedContentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.tv_receive_delete_apk),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

internal fun getAndroidVersion(sdk: Int): String? = AndroidVersionUtil.versionNameOrNull(sdk)
