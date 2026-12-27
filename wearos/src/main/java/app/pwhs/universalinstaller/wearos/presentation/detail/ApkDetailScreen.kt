package app.pwhs.universalinstaller.wearos.presentation.detail

import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.core.util.PermissionSettingsHelper
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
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
import app.pwhs.core.R as CoreR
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
    val securityScanResult by viewModel.securityScanResult.collectAsState()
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
        securityScanResult = securityScanResult,
        onInstall = viewModel::install,
        onInstallAnyway = viewModel::installAnyway,
        onUploadAndScan = viewModel::uploadAndScan,
        onRetryScan = viewModel::retryScan,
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
    securityScanResult: VtResult?,
    onInstall: () -> Unit,
    onInstallAnyway: () -> Unit,
    onUploadAndScan: () -> Unit,
    onRetryScan: () -> Unit,
    onOpenSettings: () -> Unit,
    onDelete: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    var showMalwareConfirm by remember { mutableStateOf(false) }

    val showScanAboveInstall = securityScanResult?.status == VtStatus.MALICIOUS ||
        securityScanResult?.status == VtStatus.SUSPICIOUS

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

            if (installState is InstallState.Failed) {
                item {
                    Image(
                        painter = painterResource(CoreR.drawable.ic_status_install_failed),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp).transformedHeight(this, spec),
                    )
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

            if (showScanAboveInstall && apkInfo != null) {
                item {
                    WearSecurityScanCard(
                        result = securityScanResult,
                        onUploadAndScan = onUploadAndScan,
                        onRetry = onRetryScan,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }

            val action = installState.action()
            if (action != null && apkInfo != null) {
                item {
                    Button(
                        onClick = when (action) {
                            Action.INSTALL -> {
                                if (securityScanResult?.status == VtStatus.MALICIOUS) {
                                    { showMalwareConfirm = true }
                                } else {
                                    onInstall
                                }
                            }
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

            if (!showScanAboveInstall && securityScanResult != null && apkInfo != null) {
                item {
                    WearSecurityScanCard(
                        result = securityScanResult,
                        onUploadAndScan = onUploadAndScan,
                        onRetry = onRetryScan,
                        modifier = Modifier.transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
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

    AlertDialog(
        visible = showMalwareConfirm,
        onDismissRequest = { showMalwareConfirm = false },
        title = {
            Text(
                text = stringResource(R.string.wear_scan_malicious_confirm_title),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.wear_scan_malicious_confirm_msg),
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    showMalwareConfirm = false
                    onInstall()
                },
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = { showMalwareConfirm = false },
            )
        },
    )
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
            ApkDetailContent(previewApk(), InstallState.Idle, null, {}, {}, {}, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun ApkDetailInstallingPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.Installing(0.6f), null, {}, {}, {}, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun ApkDetailFailedPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.Failed("INSTALL_FAILED_INVALID_APK"), null, {}, {}, {}, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun ApkDetailNeedsUnknownSourcesPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.NeedsUnknownSources, null, {}, {}, {}, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun ApkDetailIncompatiblePreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ApkDetailContent(previewApk(), InstallState.Incompatible("This is a phone app."), null, {}, {}, {}, {}, {}, {})
        }
    }
}
