package app.pwhs.universalinstaller.wearos.presentation.detail

import android.content.Intent
import android.provider.Settings
import app.pwhs.core.util.PermissionSettingsHelper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.data.WearApkInfo
import app.pwhs.universalinstaller.wearos.presentation.theme.UniversalInstallerTheme
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ApkDetailScreen(
    apkId: String,
    onInstallSuccess: () -> Unit,
    onDelete: () -> Unit,
    viewModel: DetailViewModel = koinViewModel(parameters = { parametersOf(apkId) }),
) {
    val apkInfo by viewModel.apkInfo.collectAsState()
    val installState by viewModel.installState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, installState) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                installState is InstallState.NeedsUnknownSources &&
                context.packageManager.canRequestPackageInstalls()
            ) {
                viewModel.resetInstallState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(installState) {
        if (installState is InstallState.Success) onInstallSuccess()
    }

    ApkDetailContent(
        apkInfo = apkInfo,
        installState = installState,
        onInstall = viewModel::install,
        onInstallAnyway = viewModel::installAnyway,
        onOpenSettings = { openUnknownSourcesSettings(context) },
        onDelete = {
            viewModel.delete()
            onDelete()
        },
    )
}

private fun openUnknownSourcesSettings(context: android.content.Context) {
    PermissionSettingsHelper.openInstallPermission(context)
}

@Composable
private fun ApkDetailContent(
    apkInfo: WearApkInfo?,
    installState: InstallState,
    onInstall: () -> Unit,
    onInstallAnyway: () -> Unit,
    onOpenSettings: () -> Unit,
    onDelete: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            if (installState is InstallState.Idle && apkInfo != null) {
                EdgeButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(stringResource(R.string.delete))
                }
            }
        },
    ) { contentPadding ->
        TransformingLazyColumn(
            contentPadding = contentPadding,
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                if (apkInfo != null) {
                    ApkDetailHeader(
                        info = apkInfo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumVerticalContentPadding(
                                top = ListHeaderDefaults.minimumTopListContentPadding,
                                bottom = 0.dp
                            ),
                    )
                } else {
                    ListHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(
                                top = ListHeaderDefaults.minimumTopListContentPadding,
                                bottom = 0.dp
                            ),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Text(stringResource(R.string.loading))
                    }
                }
            }

            if (installState is InstallState.Installing) {
                item {
                    if (installState.progress != null) {
                        CircularProgressIndicator(
                            progress = { installState.progress },
                            modifier = Modifier.size(48.dp).transformedHeight(this, spec),
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(48.dp).transformedHeight(this, spec),
                        )
                    }
                }
            }

            if (installState.hasStatus()) {
                item {
                    CenteredText(
                        text = installState.statusText(),
                        modifier = Modifier.transformedHeight(this, spec),
                    )
                }
            }

            val action = installState.action()
            if (action != null && apkInfo != null) {
                item {
                    Button(
                        onClick = when (action) {
                            Action.INSTALL -> onInstall
                            Action.INSTALL_ANYWAY -> onInstallAnyway
                            Action.RETRY -> onInstall
                            Action.OPEN_SETTINGS -> onOpenSettings
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Text(stringResource(action.labelRes))
                    }
                }
            }

            if (installState is InstallState.NeedsUnknownSources) {
                item {
                    CenteredText(
                        text = stringResource(R.string.unknown_sources_hidden),
                        modifier = Modifier.transformedHeight(this, spec),
                    )
                }
            }

            if (apkInfo != null) {
                val hasPermissions = apkInfo.permissions.isNotEmpty()
                item {
                    WearApkInfoCard(
                        info = apkInfo,
                        modifier = Modifier
                            .transformedHeight(this, spec)
                            .then(
                                if (!hasPermissions) {
                                    Modifier.minimumVerticalContentPadding(
                                        top = 0.dp,
                                        bottom = CardDefaults.minimumVerticalListContentPadding,
                                    )
                                } else Modifier
                            ),
                        transformation = SurfaceTransformation(spec),
                    )
                }
                if (hasPermissions) {
                    item {
                        WearApkPermissionsCard(
                            permissions = apkInfo.permissions,
                            modifier = Modifier
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(
                                    top = 0.dp,
                                    bottom = CardDefaults.minimumVerticalListContentPadding,
                                ),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WearApkInfoCard(
    info: WearApkInfo,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    Card(
        onClick = {},
        enabled = false,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        transformation = transformation,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.detail_section_info),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            InfoLine(stringResource(R.string.detail_version_code), info.versionCode.toString())
            if (info.minSdk > 0) {
                InfoLine(stringResource(R.string.detail_min_sdk), "API ${info.minSdk}")
            }
            if (info.targetSdk > 0) {
                InfoLine(stringResource(R.string.detail_target_sdk), "API ${info.targetSdk}")
            }
            InfoLine(
                stringResource(R.string.detail_format),
                stringResource(if (info.isBundle) R.string.detail_format_bundle else R.string.detail_format_apk),
            )
            InfoLine(
                stringResource(R.string.detail_target_device),
                stringResource(if (info.declaresWatchFeature) R.string.detail_device_watch else R.string.badge_phone_app),
            )
        }
    }
}

@Composable
private fun WearApkPermissionsCard(
    permissions: List<String>,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    val shown = permissions.take(8)
    val remaining = (permissions.size - shown.size).coerceAtLeast(0)
    Card(
        onClick = {},
        enabled = false,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        transformation = transformation,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = stringResource(R.string.detail_permissions_count, permissions.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            shown.forEach { perm ->
                val shortName = perm.substringAfterLast('.')
                Text(
                    text = "• $shortName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (remaining > 0) {
                Text(
                    text = stringResource(R.string.detail_permissions_more, remaining),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CenteredText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    )
}

private fun previewApk() = WearApkInfo(
    id = "sample.apk", fileName = "sample.apk", appName = "Sample App",
    packageName = "com.example.sample", versionName = "1.2.3", versionCode = 123,
    minSdk = 30, isBundle = false, sizeBytes = 10_000_000L, cachedFilePath = "",
    declaresWatchFeature = true,
)

@WearPreviewDevices
@Composable
private fun ApkDetailIdlePreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.Idle, {}, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun ApkDetailInstallingPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.Installing(0.6f), {}, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun ApkDetailFailedPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.Failed("INSTALL_FAILED_INVALID_APK"), {}, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun ApkDetailNeedsUnknownSourcesPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.NeedsUnknownSources, {}, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun ApkDetailIncompatiblePreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.Incompatible("This is a phone app."), {}, {}, {}, {})
        }
    }
}
