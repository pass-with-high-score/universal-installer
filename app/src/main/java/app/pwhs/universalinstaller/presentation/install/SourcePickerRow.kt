package app.pwhs.universalinstaller.presentation.install

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import android.text.format.Formatter
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.getSystemService
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.install.components.DownloadSourceContent

enum class SourceTab { Local, Download }

@Composable
internal fun SourcePicker(
    selectedTab: SourceTab,
    onTabChange: (SourceTab) -> Unit,
    isParsing: Boolean,
    downloadState: DownloadState,
    onSkipParse: (() -> Unit)?,
    onFindAutomatic: () -> Unit,
    onBrowsePackages: () -> Unit,
    onBrowseAll: () -> Unit,
    onStartDownload: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onDismissDownloadError: () -> Unit,
    onOpenDownloadHistory: () -> Unit,
    modifier: Modifier = Modifier,
    showDownloadTab: Boolean = true,
    activeDownloads: List<ActiveDownloadItem> = emptyList(),
    onPauseDownload: ((String) -> Unit)? = null,
    onResumeDownload: ((String) -> Unit)? = null,
    onCancelDownloadItem: ((String) -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (showDownloadTab) {
            SourceTabRow(
                selected = selectedTab,
                onSelect = onTabChange,
            )
            Spacer(Modifier.height(20.dp))
        }

        val effectiveTab = if (showDownloadTab) selectedTab else SourceTab.Local

        AnimatedContent(
            targetState = effectiveTab,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "source_tab",
        ) { tab ->
            when (tab) {
                SourceTab.Local -> LocalSourceContent(
                    isParsing = isParsing,
                    onSkipParse = onSkipParse,
                    onFindAutomatic = onFindAutomatic,
                    onBrowsePackages = onBrowsePackages,
                    onBrowseAll = onBrowseAll,
                )
                SourceTab.Download -> DownloadSourceContent(
                    downloadState = downloadState,
                    onStartDownload = onStartDownload,
                    onCancelDownload = onCancelDownload,
                    onDismissDownloadError = onDismissDownloadError,
                    onOpenHistory = onOpenDownloadHistory,
                    activeDownloads = activeDownloads,
                    onPauseDownload = onPauseDownload,
                    onResumeDownload = onResumeDownload,
                    onCancelItem = onCancelDownloadItem,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SourceTabRow(
    selected: SourceTab,
    onSelect: (SourceTab) -> Unit,
) {
    val options = listOf(
        Triple(SourceTab.Local, Icons.Rounded.Storage, stringResource(R.string.source_tab_local)),
        Triple(SourceTab.Download, Icons.Rounded.CloudDownload, stringResource(R.string.source_tab_download)),
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, (tab, icon, label) ->
            ToggleButton(
                checked = selected == tab,
                onCheckedChange = { onSelect(tab) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.RadioButton },
            ) {
                Icon(icon, contentDescription = null)
                Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
                Text(label)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LocalSourceContent(
    isParsing: Boolean,
    onSkipParse: (() -> Unit)?,
    onFindAutomatic: () -> Unit,
    onBrowsePackages: () -> Unit,
    onBrowseAll: () -> Unit,
) {
    val actions = listOf(
        Triple(
            Icons.Rounded.Search,
            stringResource(R.string.source_action_find_automatic),
            stringResource(R.string.source_action_find_automatic_sub) to onFindAutomatic,
        ),
        Triple(
            Icons.Rounded.FolderZip,
            stringResource(R.string.source_action_browse_packages),
            stringResource(R.string.source_action_browse_packages_sub) to onBrowsePackages,
        ),
        Triple(
            Icons.Rounded.FolderOpen,
            stringResource(R.string.source_action_browse_all),
            stringResource(R.string.source_action_browse_all_sub) to onBrowseAll,
        ),
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.source_local_header),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (isParsing) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = stringResource(R.string.file_picker_parsing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onSkipParse != null) {
                    androidx.compose.material3.TextButton(onClick = onSkipParse) {
                        Text(stringResource(R.string.dialog_menu_skip_analysis, "Skip & Install"))
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            actions.forEachIndexed { index, (icon, title, subtitleAndAction) ->
                LocalSourceAction(
                    icon = icon,
                    title = title,
                    subtitle = subtitleAndAction.first,
                    enabled = !isParsing,
                    index = index,
                    count = actions.size,
                    onClick = subtitleAndAction.second,
                )
            }
        }
    }
}

/**
 * List-style action row backed by [SegmentedListItem]: leading icon · title over subtitle · chevron.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LocalSourceAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        selected = false,
        onClick = onClick,
        enabled = enabled,
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

