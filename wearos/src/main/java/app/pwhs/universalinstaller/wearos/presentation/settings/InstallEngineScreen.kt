package app.pwhs.universalinstaller.wearos.presentation.settings

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.data.WearInstallFlags
import app.pwhs.universalinstaller.wearos.install.WearShizuku
import org.koin.androidx.compose.koinViewModel
import rikka.shizuku.Shizuku

@Composable
fun InstallEngineScreen(
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val useShizuku by viewModel.useShizuku.collectAsState()
    val useRoot by viewModel.useRoot.collectAsState()
    val shizukuStatus by viewModel.shizukuStatus.collectAsState()
    val rootAvailable by viewModel.rootAvailable.collectAsState()
    val flags by viewModel.installFlags.collectAsState()

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == WearShizuku.PERMISSION_REQUEST) {
                viewModel.onShizukuPermissionResult(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        runCatching { Shizuku.addRequestPermissionResultListener(listener) }
        onDispose {
            runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
        }
    }

    InstallEngineScreenContent(
        useShizuku = useShizuku,
        useRoot = useRoot,
        shizukuStatus = shizukuStatus,
        rootAvailable = rootAvailable,
        flags = flags,
        onSelectSystem = viewModel::selectPackageInstaller,
        onSelectShizuku = { viewModel.setUseShizuku(true) },
        onSelectRoot = { viewModel.setUseRoot(true) },
        onUpdateFlags = viewModel::updateInstallFlags,
    )
}

@Composable
fun InstallEngineScreenContent(
    useShizuku: Boolean,
    useRoot: Boolean,
    shizukuStatus: WearShizuku.Status,
    rootAvailable: Boolean,
    flags: WearInstallFlags,
    onSelectSystem: () -> Unit,
    onSelectShizuku: () -> Unit,
    onSelectRoot: () -> Unit,
    onUpdateFlags: ((WearInstallFlags) -> WearInstallFlags) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    var showSourcePicker by remember { mutableStateOf(false) }

    val shizukuActive = useShizuku && shizukuStatus == WearShizuku.Status.Ready
    val rootActive = !shizukuActive && useRoot
    val systemActive = !shizukuActive && !rootActive
    val showParams = shizukuActive || rootActive

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(contentPadding = contentPadding, state = listState) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(
                            top = ListHeaderDefaults.minimumTopListContentPadding,
                            bottom = 0.dp,
                        ),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(stringResource(R.string.settings_install_engine))
                }
            }

            item {
                RadioButton(
                    selected = systemActive,
                    onSelect = onSelectSystem,
                    label = { Text(stringResource(R.string.engine_package_installer)) },
                    secondaryLabel = { Text(stringResource(R.string.engine_package_installer_desc)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            val showRootOption = rootAvailable || rootActive
            item {
                val shizukuSummary = when (shizukuStatus) {
                    WearShizuku.Status.Ready -> stringResource(
                        if (shizukuActive) R.string.settings_shizuku_on else R.string.settings_shizuku_ready
                    )
                    WearShizuku.Status.PermissionRequired -> stringResource(R.string.settings_shizuku_permission)
                    WearShizuku.Status.Stopped -> stringResource(R.string.settings_shizuku_stopped)
                    WearShizuku.Status.Unsupported -> stringResource(R.string.settings_shizuku_unsupported)
                    WearShizuku.Status.Missing -> stringResource(R.string.settings_shizuku_missing)
                }
                val isLastItem = !showRootOption && !showParams
                RadioButton(
                    selected = shizukuActive,
                    onSelect = onSelectShizuku,
                    label = { Text("Shizuku") },
                    secondaryLabel = { Text(shizukuSummary) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .then(
                            if (isLastItem) {
                                Modifier.minimumVerticalContentPadding(
                                    top = 0.dp,
                                    bottom = ButtonDefaults.minimumVerticalListContentPadding,
                                )
                            } else Modifier
                        ),
                    transformation = SurfaceTransformation(spec),
                )
            }

            if (showRootOption) {
                item {
                    val isLastItem = !showParams
                    RadioButton(
                        selected = rootActive,
                        onSelect = onSelectRoot,
                        label = { Text("Root") },
                        secondaryLabel = {
                            Text(
                                stringResource(
                                    if (rootActive) R.string.settings_root_on else R.string.settings_root_off
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .then(
                                if (isLastItem) {
                                    Modifier.minimumVerticalContentPadding(
                                        top = 0.dp,
                                        bottom = ButtonDefaults.minimumVerticalListContentPadding,
                                    )
                                } else Modifier
                            ),
                        transformation = SurfaceTransformation(spec),
                    )
                }
            }

            if (showParams) {
                item {
                    ListSubHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Text(stringResource(R.string.engine_params_header))
                    }
                }

                item {
                    SwitchButton(
                        checked = flags.replace,
                        onCheckedChange = { v -> onUpdateFlags { it.copy(replace = v) } },
                        label = { Text(stringResource(R.string.engine_param_replace)) },
                        secondaryLabel = { Text("-r") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }

                item {
                    SwitchButton(
                        checked = flags.downgrade,
                        onCheckedChange = { v -> onUpdateFlags { it.copy(downgrade = v) } },
                        label = { Text(stringResource(R.string.engine_param_downgrade)) },
                        secondaryLabel = { Text("-d") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }

                item {
                    SwitchButton(
                        checked = flags.grantPermissions,
                        onCheckedChange = { v -> onUpdateFlags { it.copy(grantPermissions = v) } },
                        label = { Text(stringResource(R.string.engine_param_grant)) },
                        secondaryLabel = { Text("-g") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }

                item {
                    SwitchButton(
                        checked = flags.allowTest,
                        onCheckedChange = { v -> onUpdateFlags { it.copy(allowTest = v) } },
                        label = { Text(stringResource(R.string.engine_param_test)) },
                        secondaryLabel = { Text("-t") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }

                item {
                    SwitchButton(
                        checked = flags.allUsers,
                        onCheckedChange = { v -> onUpdateFlags { it.copy(allUsers = v) } },
                        label = { Text(stringResource(R.string.engine_param_all_users)) },
                        secondaryLabel = { Text("--user all") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    )
                }

                item {
                    SwitchButton(
                        checked = flags.setInstallSource,
                        onCheckedChange = { v -> onUpdateFlags { it.copy(setInstallSource = v) } },
                        label = { Text(stringResource(R.string.engine_param_install_source)) },
                        secondaryLabel = { Text("-i") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .then(
                                if (!flags.setInstallSource) {
                                    Modifier.minimumVerticalContentPadding(
                                        top = 0.dp,
                                        bottom = ButtonDefaults.minimumVerticalListContentPadding,
                                    )
                                } else Modifier
                            ),
                        transformation = SurfaceTransformation(spec),
                    )
                }

                if (flags.setInstallSource) {
                    item {
                        val presetName = SharedPrefsKeys.INSTALL_SOURCE_PRESETS
                            .firstOrNull { it.second == flags.installerPackageName }?.first
                        SettingRow(
                            title = stringResource(R.string.engine_param_source_pkg),
                            summary = presetName ?: flags.installerPackageName,
                            onClick = { showSourcePicker = true },
                            iconRes = R.drawable.ic_store,
                            modifier = Modifier
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(
                                    top = 0.dp,
                                    bottom = ButtonDefaults.minimumVerticalListContentPadding,
                                ),
                            transformation = SurfaceTransformation(spec),
                        )
                    }
                }
            }
        }
    }

    AlertDialog(
        visible = showSourcePicker,
        onDismissRequest = { showSourcePicker = false },
        title = {
            Text(
                text = stringResource(R.string.engine_param_source_pkg),
                textAlign = TextAlign.Center,
            )
        },
    ) {
        SharedPrefsKeys.INSTALL_SOURCE_PRESETS.forEach { (label, pkg) ->
            item {
                RadioButton(
                    selected = flags.installerPackageName == pkg,
                    onSelect = {
                        onUpdateFlags { it.copy(installerPackageName = pkg) }
                        showSourcePicker = false
                    },
                    label = {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    secondaryLabel = {
                        Text(pkg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
