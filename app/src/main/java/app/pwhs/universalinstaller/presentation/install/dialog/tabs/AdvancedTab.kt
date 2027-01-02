package app.pwhs.universalinstaller.presentation.install.dialog.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.domain.model.InstallerProfile
import app.pwhs.universalinstaller.presentation.install.AttachedObb
import app.pwhs.universalinstaller.presentation.install.components.ModeSpecialOptionsSection
import app.pwhs.universalinstaller.presentation.install.components.ProfilePickerCard
import app.pwhs.universalinstaller.presentation.install.dialog.components.MenuCard
import app.pwhs.universalinstaller.presentation.install.dialog.components.SplitChipPicker

internal fun androidx.compose.foundation.lazy.LazyListScope.advancedTab(
    apkInfo: ApkInfo,
    attachedObbFiles: List<AttachedObb>,
    onRemoveObb: (AttachedObb) -> Unit,
    onAttachObb: () -> Unit,
    onToggleSplit: (Int) -> Unit,
    onMergeSplits: (() -> Unit)? = null,
    allUsers: Boolean,
    selectedUserId: Int?,
    abiOverride: String? = null,
    onToggleAllUsers: (Boolean) -> Unit,
    onSelectUserId: (Int?) -> Unit,
    onSelectAbiOverride: (String?) -> Unit = {},
    profiles: List<InstallerProfile> = emptyList(),
    selectedProfileId: String? = null,
    onProfileSelected: (InstallerProfile?) -> Unit = {},
    onMappingChanged: (String, String?) -> Unit = { _, _ -> },
) {
    // 1. OBB Files
    if (apkInfo.obbFileNames.isNotEmpty() || attachedObbFiles.isNotEmpty()) {
        item(key = "obb") {
            var expanded by remember { mutableStateOf(true) }
            val obbCount = apkInfo.obbFileNames.size + attachedObbFiles.size
            MenuCard(
                title = stringResource(R.string.dialog_menu_obb),
                description = stringResource(R.string.dialog_menu_obb_desc),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                },
                expanded = expanded,
                onClick = { expanded = !expanded },
                badge = "$obbCount",
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    apkInfo.obbFileNames.forEach { name ->
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    attachedObbFiles.forEach { obb ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = obb.fileName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onRemoveObb(obb) },
                                modifier = Modifier.size(24.dp),
                            ) {
                                Text(
                                    text = "✕",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 1b. Attach OBB button
    item(key = "obb_attach") {
        MenuCard(
            title = stringResource(R.string.dialog_menu_obb_attach),
            description = stringResource(R.string.dialog_menu_obb_attach_desc),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            },
            onClick = onAttachObb,
        )
    }

    // 2. Split APKs
    if (apkInfo.splitEntries.size > 1) {
        item(key = "splits") {
            var expanded by remember { mutableStateOf(true) }
            val selectedCount = apkInfo.splitEntries.count { it.selected }
            val selectedBytes = apkInfo.splitEntries.filter { it.selected }
                .sumOf { it.sizeBytes.coerceAtLeast(0) }
            MenuCard(
                title = stringResource(R.string.dialog_menu_splits),
                description = stringResource(R.string.dialog_menu_splits_desc),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Splitscreen,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                },
                expanded = expanded,
                onClick = { expanded = !expanded },
                badge = "$selectedCount / ${apkInfo.splitEntries.size}",
            ) {
                Column {
                    if (onMergeSplits != null) {
                        OutlinedButton(
                            onClick = onMergeSplits,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CallMerge,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.antisplit_action_merge),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                    SplitChipPicker(
                        entries = apkInfo.splitEntries,
                        selectedBytes = selectedBytes,
                        onToggle = onToggleSplit,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }

    // 3. Installer Profile
    item(key = "installer_profile") {
        ProfilePickerCard(
            profiles = profiles,
            currentMappingProfileId = selectedProfileId,
            onProfileSelected = onProfileSelected,
            onMappingToggle = { profileId ->
                onMappingChanged(apkInfo.packageName, profileId)
            },
        )
    }

    // 4. Mode-specific options (Shizuku / Root / Custom / Dhizuku / microG / Default)
    item(key = "mode_special_options") {
        ModeSpecialOptionsSection(
            apkInfo = apkInfo,
            allUsers = allUsers,
            selectedUserId = selectedUserId,
            abiOverride = abiOverride,
            onToggleAllUsers = onToggleAllUsers,
            onSelectUserId = onSelectUserId,
            onSelectAbiOverride = onSelectAbiOverride,
        )
    }
}
