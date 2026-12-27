package app.pwhs.universalinstaller.wearos.presentation.manage

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import app.pwhs.core.R as CoreR
import app.pwhs.core.domain.InstalledApp
import app.pwhs.core.network.apkmirror.ApkMirrorSubmitState
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.presentation.theme.UniversalInstallerTheme
import org.koin.androidx.compose.koinViewModel

@Composable
fun ManageScreen(viewModel: ManageViewModel = koinViewModel()) {
    val apps by viewModel.apps.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val includeSystem by viewModel.includeSystem.collectAsState()
    val apkMirrorState by viewModel.apkMirrorState.collectAsState()
    val apkMirrorFullName by viewModel.apkMirrorFullName.collectAsState()
    val apkMirrorEmail by viewModel.apkMirrorEmail.collectAsState()
    val extractState by viewModel.extractState.collectAsState()
    ManageScreenContent(
        apps = apps,
        isLoading = isLoading,
        includeSystem = includeSystem,
        showApkMirrorAction = viewModel.isApkMirrorConfigured,
        apkMirrorState = apkMirrorState,
        apkMirrorFullName = apkMirrorFullName,
        apkMirrorEmail = apkMirrorEmail,
        extractState = extractState,
        sourceDirOf = viewModel::sourceDirOf,
        onToggleSystem = viewModel::toggleSystemApps,
        onOpen = viewModel::openAppInfo,
        onUninstall = viewModel::uninstall,
        onExtractApk = viewModel::extractApk,
        onDismissExtract = viewModel::dismissExtract,
        onSubmitApkMirror = viewModel::submitToApkMirror,
        onConfirmApkMirrorUpload = viewModel::confirmApkMirrorUpload,
        onCancelApkMirror = viewModel::cancelApkMirrorSubmit,
        onDismissApkMirror = viewModel::dismissApkMirrorSubmit,
    )
}

@Composable
fun ManageScreenContent(
    apps: List<InstalledApp>,
    isLoading: Boolean,
    includeSystem: Boolean,
    showApkMirrorAction: Boolean,
    apkMirrorState: ApkMirrorSubmitState,
    apkMirrorFullName: String,
    apkMirrorEmail: String,
    extractState: WearExtractState,
    sourceDirOf: (String) -> String?,
    onToggleSystem: () -> Unit,
    onOpen: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onExtractApk: (InstalledApp) -> Unit,
    onDismissExtract: () -> Unit,
    onSubmitApkMirror: (InstalledApp) -> Unit,
    onConfirmApkMirrorUpload: (String, String, String) -> Unit,
    onCancelApkMirror: () -> Unit,
    onDismissApkMirror: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    var selectedApp by remember { mutableStateOf<InstalledApp?>(null) }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(contentPadding = contentPadding, state = listState) {
            item {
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
                    Text(stringResource(R.string.manage_title))
                }
            }

            item {
                Button(
                    onClick = onToggleSystem,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(
                        stringResource(
                            if (includeSystem) R.string.manage_hide_system
                            else R.string.manage_show_system
                        )
                    )
                }
            }

            items(apps.size, key = { apps[it].packageName }) { index ->
                val app = apps[index]
                val isLast = index == apps.size - 1
                val itemModifier = Modifier
                    .transformedHeight(this, spec)
                    .then(
                        if (isLast) {
                            Modifier.minimumVerticalContentPadding(
                                top = 0.dp,
                                bottom = ButtonDefaults.minimumVerticalListContentPadding
                            )
                        } else Modifier
                    )
                InstalledAppRow(
                    app = app,
                    sourceDir = sourceDirOf(app.packageName),
                    onOpen = { selectedApp = app },
                    onUninstall = { onUninstall(app.packageName) },
                    modifier = itemModifier,
                    transformation = SurfaceTransformation(spec),
                )
            }

            if (apps.isEmpty()) {
                item {
                    if (isLoading) {
                        Text(
                            text = stringResource(R.string.loading),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(
                                    top = 0.dp,
                                    bottom = ButtonDefaults.minimumVerticalListContentPadding
                                ),
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(
                                    top = 0.dp,
                                    bottom = ButtonDefaults.minimumVerticalListContentPadding
                                ),
                        ) {
                            Image(
                                painter = painterResource(CoreR.drawable.ic_empty_not_found),
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = stringResource(R.string.manage_empty),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }

    WearAppActionDialog(
        app = selectedApp,
        showApkMirrorAction = showApkMirrorAction,
        onDismiss = { selectedApp = null },
        onExtractApk = onExtractApk,
        onSubmitApkMirror = onSubmitApkMirror,
        onOpenAppInfo = { onOpen(it.packageName) },
    )

    WearExtractDialog(
        state = extractState,
        onDismiss = onDismissExtract,
    )

    WearApkMirrorDialog(
        state = apkMirrorState,
        initialFullName = apkMirrorFullName,
        initialEmail = apkMirrorEmail,
        onConfirmUpload = onConfirmApkMirrorUpload,
        onCancel = onCancelApkMirror,
        onDismiss = onDismissApkMirror,
    )
}

private fun previewApp(name: String, pkg: String, size: Long) = InstalledApp(
    packageName = pkg, appName = name, versionName = "2.1.0",
    isSystemApp = false, sizeBytes = size,
)

@WearPreviewDevices
@Composable
private fun ManageScreenPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ManageScreenContent(
                apps = listOf(
                    previewApp("Watch Face Studio", "com.example.wfs", 15_000_000L),
                    previewApp("Sleep Tracker", "com.example.sleep", 8_400_000L),
                ),
                isLoading = false,
                includeSystem = false,
                showApkMirrorAction = true,
                apkMirrorState = ApkMirrorSubmitState.Idle,
                apkMirrorFullName = "",
                apkMirrorEmail = "",
                extractState = WearExtractState.Idle,
                sourceDirOf = { null },
                onToggleSystem = {},
                onOpen = {},
                onUninstall = {},
                onExtractApk = {},
                onDismissExtract = {},
                onSubmitApkMirror = {},
                onConfirmApkMirrorUpload = { _, _, _ -> },
                onCancelApkMirror = {},
                onDismissApkMirror = {},
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun ManageScreenEmptyPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            ManageScreenContent(
                apps = emptyList(),
                isLoading = false,
                includeSystem = false,
                showApkMirrorAction = false,
                apkMirrorState = ApkMirrorSubmitState.Idle,
                apkMirrorFullName = "",
                apkMirrorEmail = "",
                extractState = WearExtractState.Idle,
                sourceDirOf = { null },
                onToggleSystem = {},
                onOpen = {},
                onUninstall = {},
                onExtractApk = {},
                onDismissExtract = {},
                onSubmitApkMirror = {},
                onConfirmApkMirrorUpload = { _, _, _ -> },
                onCancelApkMirror = {},
                onDismissApkMirror = {},
            )
        }
    }
}
