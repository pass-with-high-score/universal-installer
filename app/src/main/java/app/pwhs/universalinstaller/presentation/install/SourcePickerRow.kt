package app.pwhs.universalinstaller.presentation.install

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        val tabColors = ToggleButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        ToggleButton(
            checked = selected == SourceTab.Local,
            onCheckedChange = { onSelect(SourceTab.Local) },
            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
            colors = tabColors,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.weight(1f).height(52.dp),
        ) {
            Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.source_tab_local), style = MaterialTheme.typography.titleMedium)
        }
        ToggleButton(
            checked = selected == SourceTab.Download,
            onCheckedChange = { onSelect(SourceTab.Download) },
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
            colors = tabColors,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.weight(1f).height(52.dp),
        ) {
            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.source_tab_download), style = MaterialTheme.typography.titleMedium)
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
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.source_local_header),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp),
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
                    LoadingIndicator(modifier = Modifier.size(22.dp))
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
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val topShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
            val midShape = RoundedCornerShape(4.dp)
            val botShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
            LocalSourceAction(
                icon = Icons.Rounded.Search,
                title = stringResource(R.string.source_action_find_automatic),
                subtitle = stringResource(R.string.source_action_find_automatic_sub),
                enabled = !isParsing,
                shape = topShape,
                onClick = onFindAutomatic,
            )
            LocalSourceAction(
                icon = Icons.Rounded.FolderZip,
                title = stringResource(R.string.source_action_browse_packages),
                subtitle = stringResource(R.string.source_action_browse_packages_sub),
                enabled = !isParsing,
                shape = midShape,
                onClick = onBrowsePackages,
            )
            LocalSourceAction(
                icon = Icons.Rounded.FolderOpen,
                title = stringResource(R.string.source_action_browse_all),
                subtitle = stringResource(R.string.source_action_browse_all_sub),
                enabled = !isParsing,
                shape = botShape,
                onClick = onBrowseAll,
            )
        }
    }
}

/**
 * M3 Expressive segmented list action row: leading icon · title over subtitle · chevron.
 * Clips before clickable so ripples respect the exact outer/inner rounded corners.
 */
@Composable
private fun LocalSourceAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
            Spacer(Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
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

