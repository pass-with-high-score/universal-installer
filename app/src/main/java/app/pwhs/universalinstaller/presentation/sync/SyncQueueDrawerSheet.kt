package app.pwhs.universalinstaller.presentation.sync

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.sync.quickdrop.QuickDropHistoryCard
import app.pwhs.universalinstaller.presentation.sync.quickdrop.QuickDropHistoryItem
import java.io.File
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

/**
 * Compact docked peek bar anchored at the bottom of the Spatial Radar Stage.
 * Keeps the main viewport clean while surfacing live counts with a 1-tap expand trigger.
 */
@Composable
fun SyncBottomPeekBar(
    isQuickDropMode: Boolean,
    sharedCount: Int,
    receivedCount: Int,
    quickDropHistoryCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(32.dp)
                    .height(3.dp)
                    .background(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        shape = CircleShape,
                    ),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (isQuickDropMode) Icons.Rounded.History else Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    val label = if (isQuickDropMode) {
                        stringResource(R.string.sync_peek_quickdrop_history, quickDropHistoryCount)
                    } else {
                        stringResource(R.string.sync_peek_lan_queue, sharedCount, receivedCount)
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Expandable LAN Queue sheet with a 2-segment Shared / Received switcher.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncLanQueueSheet(
    uiState: SyncUiState,
    selectedSegment: Int,
    onSelectSegment: (Int) -> Unit,
    onPickFiles: () -> Unit,
    onDeleteSharedFile: (File) -> Unit,
    onInstallReceivedApk: (File) -> Unit,
    onDeleteReceivedFile: (File) -> Unit,
    onToggleServer: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedSegment == 0,
                    onClick = { onSelectSegment(0) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                ) {
                    Text(
                        text = "${stringResource(R.string.sync_tab_send)} (${uiState.sharedFiles.size})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SegmentedButton(
                    selected = selectedSegment == 1,
                    onClick = { onSelectSegment(1) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                ) {
                    Text(
                        text = "${stringResource(R.string.sync_tab_receive)} (${uiState.receivedFiles.size})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (selectedSegment == 0) {
                    if (uiState.sharedFiles.isNotEmpty()) {
                        items(uiState.sharedFiles, key = { it.absolutePath }) { file ->
                            SyncPackageItemCard(
                                file = file,
                                isReceived = false,
                                onDelete = { onDeleteSharedFile(file) },
                            )
                        }
                        item(key = "add_more_shared") {
                            FilledTonalButton(
                                onClick = onPickFiles,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 12.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.sync_add_files_to_share))
                            }
                        }
                    } else {
                        item(key = "empty_shared") {
                            SyncEmptyStateCard(
                                icon = Icons.Rounded.FolderOpen,
                                title = stringResource(R.string.sync_send_empty_title),
                                description = stringResource(R.string.sync_send_empty_desc),
                                actionButtonText = stringResource(R.string.sync_add_files_to_share),
                                onActionClick = onPickFiles,
                            )
                        }
                    }
                } else {
                    if (uiState.receivedFiles.isNotEmpty()) {
                        items(uiState.receivedFiles, key = { it.absolutePath }) { file ->
                            SyncPackageItemCard(
                                file = file,
                                isReceived = true,
                                onInstall = { onInstallReceivedApk(file) },
                                onDelete = { onDeleteReceivedFile(file) },
                            )
                        }
                    } else {
                        item(key = "empty_received") {
                            SyncEmptyStateCard(
                                icon = Icons.Rounded.Inbox,
                                title = stringResource(R.string.sync_receive_empty_title),
                                description = stringResource(R.string.sync_receive_empty_desc),
                                actionButtonText = if (uiState.state != SyncState.RUNNING) {
                                    stringResource(R.string.sync_receive_start_server_btn)
                                } else null,
                                onActionClick = if (uiState.state != SyncState.RUNNING) {
                                    {
                                        onToggleServer(true)
                                        onDismiss()
                                    }
                                } else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Expandable Quick Drop Recent History sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncQuickDropHistorySheet(
    items: List<QuickDropHistoryItem>,
    deletingDropIds: Set<String>,
    onCopyPin: (String) -> Unit,
    onDeleteItem: (QuickDropHistoryItem) -> Unit,
    onClearExpired: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            if (items.isEmpty()) {
                SyncEmptyStateCard(
                    icon = Icons.Rounded.History,
                    title = stringResource(R.string.quick_drop_history_title),
                    description = stringResource(R.string.quick_drop_history_empty_desc),
                )
            } else {
                QuickDropHistoryCard(
                    items = items,
                    deletingDropIds = deletingDropIds,
                    onCopyPin = onCopyPin,
                    onDeleteItem = onDeleteItem,
                    onClearExpired = onClearExpired,
                )
            }
        }
    }
}

/**
 * Help Bottom Sheet holding the 3-step LAN Send & Receive guides so they don't clutter the stage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncHelpBottomSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SyncSendHowItWorksCard()
            SyncReceiveHowItWorksCard()
            Spacer(Modifier.height(4.dp))
        }
    }
}
