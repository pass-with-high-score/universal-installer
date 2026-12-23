package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.core.telemetry.TelemetryEvents
import app.pwhs.core.util.copyToClipboard
import app.pwhs.universalinstaller.R
import kotlinx.coroutines.launch

@Composable
internal fun InspectorManifestTab(
    manifestXml: String?,
    isLoading: Boolean,
    error: String?,
    packageName: String,
    onRequestLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var wrapLines by remember { mutableStateOf(false) }
    var activeMatchIdx by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { onRequestLoad() }

    val lines = remember(manifestXml) { manifestXml?.lines().orEmpty() }
    val matchLines = remember(lines, query) {
        if (query.isBlank()) emptyList()
        else lines.mapIndexedNotNull { idx, line ->
            if (line.contains(query, ignoreCase = true)) idx else null
        }
    }

    LaunchedEffect(matchLines) {
        activeMatchIdx = 0
        if (matchLines.isNotEmpty()) {
            listState.animateScrollToItem(matchLines[0])
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/xml"),
    ) { uri ->
        val content = manifestXml ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(context, context.getString(R.string.inspector_manifest_saved), Toast.LENGTH_SHORT).show()
            AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_MANIFEST_SAVE)
        }.onFailure { err ->
            Toast.makeText(context, err.message ?: "Save failed", Toast.LENGTH_SHORT).show()
        }
    }

    when {
        isLoading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        error != null || manifestXml.isNullOrBlank() -> {
            Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = error ?: stringResource(R.string.inspector_manifest_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        else -> {
            Column(modifier = modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.inspector_manifest_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (matchLines.isNotEmpty()) {
                                Text(
                                    text = "${activeMatchIdx + 1}/${matchLines.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 2.dp),
                                )
                                IconButton(onClick = {
                                    activeMatchIdx = if (activeMatchIdx > 0) activeMatchIdx - 1 else matchLines.lastIndex
                                    scope.launch { listState.animateScrollToItem(matchLines[activeMatchIdx]) }
                                }) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null)
                                }
                                IconButton(onClick = {
                                    activeMatchIdx = (activeMatchIdx + 1) % matchLines.size
                                    scope.launch { listState.animateScrollToItem(matchLines[activeMatchIdx]) }
                                }) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
                                }
                            }
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = null)
                                }
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = wrapLines,
                        onClick = { wrapLines = !wrapLines },
                        label = { Text(stringResource(R.string.inspector_manifest_wrap)) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_MANIFEST_COPY)
                            context.copyToClipboard(manifestXml)
                            Toast.makeText(
                                context,
                                context.getString(R.string.manage_copied_toast, "AndroidManifest.xml"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                        label = { Text(stringResource(R.string.inspector_manifest_copy_all)) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            val fileName = if (packageName.isNotBlank()) "${packageName}_AndroidManifest.xml" else "AndroidManifest.xml"
                            saveLauncher.launch(fileName)
                        },
                        leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
                        label = { Text(stringResource(R.string.inspector_manifest_save)) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_MANIFEST_SHARE)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "AndroidManifest.xml")
                                putExtra(Intent.EXTRA_TEXT, manifestXml)
                            }
                            context.startActivity(Intent.createChooser(intent, "AndroidManifest.xml"))
                        },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        label = { Text(stringResource(R.string.inspector_action_share_report)) },
                    )
                }

                val highlightBg = MaterialTheme.colorScheme.tertiaryContainer
                val highlightFg = MaterialTheme.colorScheme.onTertiaryContainer
                val activeBg = MaterialTheme.colorScheme.primaryContainer
                val activeFg = MaterialTheme.colorScheme.onPrimaryContainer
                val lineNumWidth = (lines.size.toString().length * 9 + 12).dp
                val hScroll = rememberScrollState()

                SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (wrapLines) Modifier else Modifier.horizontalScroll(hScroll)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        itemsIndexed(lines) { idx, line ->
                            val isActiveLine = matchLines.getOrNull(activeMatchIdx) == idx
                            val annotated = remember(line, query, isActiveLine, highlightBg, highlightFg, activeBg, activeFg) {
                                buildAnnotatedString {
                                    append(line)
                                    if (query.isNotBlank()) {
                                        val lowerLine = line.lowercase()
                                        val lowerQuery = query.lowercase()
                                        var start = 0
                                        while (true) {
                                            val hit = lowerLine.indexOf(lowerQuery, start)
                                            if (hit < 0) break
                                            addStyle(
                                                SpanStyle(
                                                    background = if (isActiveLine) activeBg else highlightBg,
                                                    color = if (isActiveLine) activeFg else highlightFg,
                                                ),
                                                hit,
                                                hit + query.length,
                                            )
                                            start = hit + query.length
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .then(if (wrapLines) Modifier.fillMaxWidth() else Modifier)
                                    .background(
                                        if (isActiveLine) activeBg.copy(alpha = 0.25f) else androidx.compose.ui.graphics.Color.Transparent
                                    )
                                    .padding(vertical = 1.dp),
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    textAlign = TextAlign.End,
                                    modifier = Modifier
                                        .widthIn(min = lineNumWidth)
                                        .padding(end = 10.dp),
                                )
                                Text(
                                    text = annotated,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    softWrap = wrapLines,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
