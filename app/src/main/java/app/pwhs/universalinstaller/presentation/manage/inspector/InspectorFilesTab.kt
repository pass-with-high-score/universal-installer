package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Intent
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.pwhs.universalinstaller.BuildConfig
import app.pwhs.universalinstaller.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun InspectorFilesTab(
    overview: AppTechnicalOverview?,
    splits: List<SplitApkItem>,
    isExternalApk: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val availableApks = remember(overview, splits) {
        if (splits.isNotEmpty()) splits
        else if (overview != null && overview.sourceDir.isNotBlank()) {
            listOf(
                SplitApkItem(
                    name = "base.apk",
                    path = overview.sourceDir,
                    sizeBytes = overview.totalApkBytes,
                    category = SplitCategory.Base,
                )
            )
        } else emptyList()
    }

    var selectedSplitIndex by remember(availableApks) { mutableIntStateOf(0) }
    val activeSplit = availableApks.getOrNull(selectedSplitIndex)

    var entries by remember { mutableStateOf<List<ApkArchiveEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var currentDir by remember(activeSplit?.path) { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var previewEntry by remember { mutableStateOf<ApkArchiveEntry?>(null) }
    var pendingSaveEntry by remember { mutableStateOf<ApkArchiveEntry?>(null) }

    LaunchedEffect(activeSplit?.path) {
        val path = activeSplit?.path
        if (path.isNullOrBlank()) {
            entries = emptyList()
            loadError = null
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        loadError = null
        val result = withContext(Dispatchers.IO) {
            runCatching { InspectorFilesExplorer.loadEntries(File(path)) }
        }
        result.onSuccess { loaded ->
            entries = loaded
        }.onFailure { err ->
            entries = emptyList()
            loadError = err.message ?: context.getString(R.string.inspector_files_empty)
        }
        isLoading = false
    }

    BackHandler(enabled = currentDir.isNotEmpty() && query.isBlank() && previewEntry == null) {
        currentDir = currentDir.substringBeforeLast('/', "")
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val entry = pendingSaveEntry
        pendingSaveEntry = null
        val apkPath = activeSplit?.path
        if (uri == null || entry == null || apkPath.isNullOrBlank()) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("Cannot open destination")
                    out.use { stream ->
                        InspectorFilesExplorer.extractEntryToStream(File(apkPath), entry.path, stream)
                    }
                }
            }
            result.onSuccess {
                Toast.makeText(
                    context,
                    context.getString(R.string.inspector_files_saved, entry.name),
                    Toast.LENGTH_SHORT,
                ).show()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    context.getString(R.string.inspector_files_save_failed, err.message ?: "error"),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val requestSave: (ApkArchiveEntry) -> Unit = { entry ->
        pendingSaveEntry = entry
        saveLauncher.launch(entry.name)
    }

    val requestShare: (ApkArchiveEntry) -> Unit = { entry ->
        val apkPath = activeSplit?.path
        if (!apkPath.isNullOrBlank()) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        InspectorFilesExplorer.extractEntryToShareFile(
                            apkFile = File(apkPath),
                            entryPath = entry.path,
                            cacheRoot = context.cacheDir,
                        )
                    }
                }
                result.onSuccess { sharedFile ->
                    runCatching {
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${BuildConfig.APPLICATION_ID}.fileprovider",
                            sharedFile,
                        )
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = InspectorFilesExplorer.guessMimeType(entry.name)
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, entry.name))
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.inspector_files_save_failed, err.message ?: "error"),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        context.getString(R.string.inspector_files_save_failed, err.message ?: "error"),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    val isSearching = query.isNotBlank()
    val directoryNodes = remember(entries, currentDir, isSearching) {
        if (isSearching) emptyList()
        else InspectorFilesExplorer.buildDirectoryNodes(entries, currentDir)
    }
    val searchMatches = remember(entries, query) {
        InspectorFilesExplorer.filterEntries(entries, query)
    }
    val breadcrumbs = remember(currentDir) {
        InspectorFilesExplorer.breadcrumbs(currentDir)
    }
    val totalUncompressed = remember(entries) { entries.sumOf { it.sizeBytes } }

    Column(modifier = modifier.fillMaxSize()) {
        if (availableApks.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                availableApks.forEachIndexed { index, split ->
                    FilterChip(
                        selected = index == selectedSplitIndex,
                        onClick = { selectedSplitIndex = index },
                        label = {
                            Text(
                                text = split.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.inspector_files_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        if (!isSearching) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                breadcrumbs.forEachIndexed { idx, (dirPath, label) ->
                    val isCurrent = idx == breadcrumbs.lastIndex
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.clickable(enabled = !isCurrent) { currentDir = dirPath },
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    if (!isCurrent) {
                        Text(
                            text = "/",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                }
            }
        }

        if (!isLoading && loadError == null && entries.isNotEmpty()) {
            val summaryText = if (isSearching) {
                stringResource(R.string.inspector_files_search_count, searchMatches.size)
            } else {
                stringResource(
                    R.string.inspector_files_summary,
                    entries.size,
                    Formatter.formatFileSize(context, totalUncompressed),
                )
            }
            Text(
                text = summaryText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            loadError != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = loadError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            isSearching && searchMatches.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.inspector_files_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            !isSearching && directoryNodes.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.inspector_files_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    if (!isSearching && currentDir.isNotEmpty()) {
                        item(key = "__parent__") {
                            ParentFolderRow(
                                onClick = { currentDir = currentDir.substringBeforeLast('/', "") },
                            )
                            HorizontalDivider(modifier = Modifier.padding(start = 60.dp))
                        }
                    }

                    if (isSearching) {
                        items(searchMatches, key = { it.path }) { entry ->
                            ArchiveFileRow(
                                entry = entry,
                                showParentPath = true,
                                onClick = { previewEntry = entry },
                                onExtractClick = { requestSave(entry) },
                            )
                            HorizontalDivider(modifier = Modifier.padding(start = 60.dp))
                        }
                    } else {
                        items(
                            items = directoryNodes,
                            key = { node ->
                                when (node) {
                                    is ArchiveTreeNode.Folder -> "dir:${node.path}"
                                    is ArchiveTreeNode.FileEntry -> "file:${node.entry.path}"
                                }
                            },
                        ) { node ->
                            when (node) {
                                is ArchiveTreeNode.Folder -> ArchiveFolderRow(
                                    folder = node,
                                    onClick = { currentDir = node.path },
                                )
                                is ArchiveTreeNode.FileEntry -> ArchiveFileRow(
                                    entry = node.entry,
                                    showParentPath = false,
                                    onClick = { previewEntry = node.entry },
                                    onExtractClick = { requestSave(node.entry) },
                                )
                            }
                            HorizontalDivider(modifier = Modifier.padding(start = 60.dp))
                        }
                    }
                }
            }
        }
    }

    val selectedEntry = previewEntry
    val apkPath = activeSplit?.path
    if (selectedEntry != null && !apkPath.isNullOrBlank()) {
        InspectorFilePreviewSheet(
            apkFilePath = apkPath,
            entry = selectedEntry,
            packageName = overview?.packageName.orEmpty(),
            isExternalApk = isExternalApk,
            onDismiss = { previewEntry = null },
            onSaveEntry = requestSave,
            onShareEntry = requestShare,
        )
    }
}
