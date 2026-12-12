package app.pwhs.universalinstaller.presentation.setting.profile.edit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Storefront
import app.pwhs.universalinstaller.domain.model.BackendIcon
import app.pwhs.universalinstaller.domain.model.InstallBackend
import app.pwhs.universalinstaller.presentation.setting.profile.PackageNamePickerDialog
import app.pwhs.universalinstaller.util.DhizukuCompat
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.InstallerProfile
import app.pwhs.universalinstaller.presentation.composable.SettingsSection
import app.pwhs.universalinstaller.presentation.setting.SettingViewModel
import org.koin.androidx.compose.koinViewModel
import java.util.UUID

@Composable
fun ProfileEditScreen(
    profileId: String?,
    viewModel: SettingViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    
    var name by remember { mutableStateOf("") }
    var installerPkg by remember { mutableStateOf("") }
    var backend by remember { mutableStateOf("Default") }
    var flags by remember { mutableStateOf(ProfileFlagsState()) }
    var showInstallerPicker by remember { mutableStateOf(false) }

    // True from the moment Save is tapped until the DataStore write commits and we
    // finish the activity. Drives the spinner + disabled Save action so the user
    // can't double-tap (which would enqueue a second write / second finish).
    var isSaving by remember { mutableStateOf(false) }

    val originalProfile = remember(profileId, uiState.installerProfiles) {
        uiState.installerProfiles.find { it.id == profileId }
    }

    LaunchedEffect(originalProfile) {
        originalProfile?.let {
            name = it.name
            installerPkg = it.installerPackageName ?: ""
            backend = it.preferredBackend ?: "Default"
            flags = ProfileFlagsState(
                replaceExisting = it.replaceExisting,
                allowTest = it.allowTest,
                requestDowngrade = it.requestDowngrade,
                grantAllPermissions = it.grantAllPermissions,
                bypassLowTargetSdk = it.bypassLowTargetSdk,
                allUsers = it.allUsers,
                allowRestrictedPermissions = it.allowRestrictedPermissions,
                dontKillApp = it.dontKillApp,
                disableVerification = it.disableVerification,
                enableRollback = it.enableRollback,
                requestUpdateOwnership = it.requestUpdateOwnership,
                deleteApkAfterInstall = it.deleteApkAfterInstall,
                autoOpenAfterInstall = it.autoOpenAfterInstall,
            )
        }
    }

    ProfileEditUi(
        isNew = profileId == null,
        isSaving = isSaving,
        name = name,
        onNameChange = { name = it },
        installerPkg = installerPkg,
        onInstallerPkgChange = { installerPkg = it },
        onOpenInstallerPicker = { showInstallerPicker = true },
        backend = backend,
        onBackendChange = { backend = it },
        rootSupported = uiState.rootSupported,
        rootState = uiState.rootState,
        flags = flags,
        onFlagsChange = { flags = it },
        onBack = { (context as? android.app.Activity)?.finish() },
        onSave = {
            if (name.isNotBlank() && !isSaving) {
                isSaving = true
                val profile = (originalProfile ?: InstallerProfile(id = UUID.randomUUID().toString(), name = "")).copy(
                    name = name,
                    installerPackageName = installerPkg.ifBlank { null },
                    preferredBackend = if (backend == "Default") null else backend,
                    replaceExisting = flags.replaceExisting,
                    allowTest = flags.allowTest,
                    requestDowngrade = flags.requestDowngrade,
                    grantAllPermissions = flags.grantAllPermissions,
                    bypassLowTargetSdk = flags.bypassLowTargetSdk,
                    allUsers = flags.allUsers,
                    allowRestrictedPermissions = flags.allowRestrictedPermissions,
                    dontKillApp = flags.dontKillApp,
                    disableVerification = flags.disableVerification,
                    enableRollback = flags.enableRollback,
                    requestUpdateOwnership = flags.requestUpdateOwnership,
                    deleteApkAfterInstall = flags.deleteApkAfterInstall,
                    autoOpenAfterInstall = flags.autoOpenAfterInstall,
                )
                // finish() only after the write commits — see saveProfile's doc.
                viewModel.saveProfile(profile) {
                    (context as? android.app.Activity)?.finish()
                }
            }
        }
    )

    if (showInstallerPicker) {
        PackageNamePickerDialog(
            initialValue = installerPkg,
            onDismiss = { showInstallerPicker = false },
            onConfirm = { picked ->
                installerPkg = picked
                showInstallerPicker = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileEditUi(
    isNew: Boolean,
    isSaving: Boolean,
    name: String,
    onNameChange: (String) -> Unit,
    installerPkg: String,
    onInstallerPkgChange: (String) -> Unit,
    onOpenInstallerPicker: () -> Unit,
    backend: String,
    onBackendChange: (String) -> Unit,
    rootSupported: Boolean,
    rootState: app.pwhs.universalinstaller.presentation.install.controller.RootState,
    flags: ProfileFlagsState,
    onFlagsChange: (ProfileFlagsState) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val navBarPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            LargeTopAppBar(
                expandedHeight = 120.dp,
                title = {
                    Text(
                        text = if (isNew) stringResource(R.string.profile_create_title) else stringResource(R.string.profile_edit_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onSave, enabled = name.isNotBlank() && !isSaving) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.profile_save),
                                tint = if (name.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = navBarPadding + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item {
                SettingsSection(
                    title = "General",
                    icon = Icons.Rounded.Badge
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = onNameChange,
                            label = { Text(stringResource(R.string.profile_name_label)) },
                            placeholder = { Text(stringResource(R.string.profile_name_placeholder)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium
                        )

                        OutlinedTextField(
                            value = installerPkg,
                            onValueChange = onInstallerPkgChange,
                            label = { Text(stringResource(R.string.setting_shizuku_installer_label)) },
                            placeholder = { Text("com.android.vending") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                            trailingIcon = {
                                IconButton(onClick = onOpenInstallerPicker) {
                                    Icon(Icons.Rounded.Storefront, contentDescription = null)
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                        )
                    }
                }
            }

            item {
                SettingsSection(
                    title = stringResource(R.string.setting_install_mode_title),
                    icon = Icons.Rounded.Layers
                ) {
                    // Mirrors the main Settings install-mode picker: segmented row, Root
                    // dimmed when no su binary on this device, hidden entirely on store
                    // flavor (which has no libsu).
                    val rootSelectable = rootState == app.pwhs.universalinstaller.presentation.install.controller.RootState.READY ||
                        rootState == app.pwhs.universalinstaller.presentation.install.controller.RootState.DENIED ||
                        rootState == app.pwhs.universalinstaller.presentation.install.controller.RootState.UNKNOWN
                    val options = buildList {
                        add("Default")
                        add("Shizuku")
                        if (DhizukuCompat.isSupported) {
                            add("Dhizuku")
                        }
                        if (rootSupported) add("Root")
                        add("Custom")
                        add("MicroG")
                    }
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            options.forEach { b ->
                                val enabled = b != "Root" || rootSelectable
                                val selected = backend == b
                                FilterChip(
                                    selected = selected,
                                    onClick = { if (backend != b) onBackendChange(b) },
                                    enabled = enabled,
                                    label = {
                                        Text(
                                            text = when (b) {
                                                "Default" -> stringResource(R.string.setting_install_mode_default)
                                                "Shizuku" -> stringResource(R.string.setting_install_mode_shizuku)
                                                "Dhizuku" -> stringResource(R.string.setting_install_mode_dhizuku)
                                                "Root" -> stringResource(R.string.setting_install_mode_root)
                                                "MicroG" -> stringResource(R.string.installer_mode_microg)
                                                else -> stringResource(R.string.setting_install_mode_custom)
                                            },
                                        )
                                    },
                                    leadingIcon = {
                                        val installBackend = when (b) {
                                            "Default" -> InstallBackend.DEFAULT
                                            "Shizuku" -> InstallBackend.SHIZUKU
                                            "Dhizuku" -> InstallBackend.DHIZUKU
                                            "Root" -> InstallBackend.ROOT
                                            "MicroG" -> InstallBackend.MICROG
                                            else -> InstallBackend.CUSTOM
                                        }
                                        BackendIcon(
                                            backend = installBackend,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            item {
                ProfileInstallFlagsSection(
                    flags = flags,
                    onFlagsChange = onFlagsChange,
                )
            }

            item {
                ProfilePostInstallSection(
                    flags = flags,
                    onFlagsChange = onFlagsChange,
                )
            }
        }
    }
}
