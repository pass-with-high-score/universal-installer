package app.pwhs.universalinstaller.presentation.install.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo

enum class ApkDetailSection {
    INFO,
    SECURITY,
    CERTIFICATE,
    SPLITS_OBB,
    PERMISSIONS,
    OPTIONS,
}

private data class DetailChipSpec(
    val section: ApkDetailSection,
    val label: String,
    val icon: ImageVector,
)

/**
 * Top horizontal row of toggleable action chips for the expanded APK install detail sheet.
 * Lets users inspect only the section they care about instead of dumping 10+ cards at once.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ApkInfoDetailSectionBar(
    apkInfo: ApkInfo,
    vtDisabled: Boolean,
    selected: ApkDetailSection,
    onSelect: (ApkDetailSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val infoLabel = stringResource(R.string.dialog_tab_info)
    val securityLabel = stringResource(R.string.dialog_tab_security)
    val certificateLabel = stringResource(R.string.apk_detail_section_certificate)
    val splitsBaseLabel = stringResource(R.string.apk_detail_section_splits)
    val permissionsBaseLabel = stringResource(R.string.manage_action_permissions)
    val optionsLabel = stringResource(R.string.dialog_tab_advanced)

    val chips = buildList {
        add(DetailChipSpec(ApkDetailSection.INFO, infoLabel, Icons.Rounded.Info))
        if (!vtDisabled || apkInfo.trackers.isNotEmpty()) {
            add(DetailChipSpec(ApkDetailSection.SECURITY, securityLabel, Icons.Rounded.Security))
        }
        add(DetailChipSpec(ApkDetailSection.CERTIFICATE, certificateLabel, Icons.Rounded.VerifiedUser))
        val splitsLabel = if (apkInfo.splitEntries.size > 1) {
            "$splitsBaseLabel (${apkInfo.splitEntries.size})"
        } else {
            splitsBaseLabel
        }
        add(DetailChipSpec(ApkDetailSection.SPLITS_OBB, splitsLabel, Icons.Rounded.Extension))
        if (apkInfo.permissions.isNotEmpty()) {
            add(
                DetailChipSpec(
                    ApkDetailSection.PERMISSIONS,
                    "$permissionsBaseLabel (${apkInfo.permissions.size})",
                    Icons.Rounded.Lock,
                ),
            )
        }
        add(DetailChipSpec(ApkDetailSection.OPTIONS, optionsLabel, Icons.Rounded.Tune))
    }

    val listState = rememberLazyListState()
    LaunchedEffect(selected, chips.size) {
        val index = chips.indexOfFirst { it.section == selected }
        if (index >= 0) {
            listState.animateScrollToItem(index)
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(chips, key = { it.section.name }) { chip ->
            val isSelected = selected == chip.section
            FilledTonalToggleButton(
                checked = isSelected,
                onCheckedChange = { onSelect(chip.section) },
                shapes = ToggleButtonDefaults.shapesFor(36.dp),
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp),
            ) {
                Icon(
                    imageVector = chip.icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = chip.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}
