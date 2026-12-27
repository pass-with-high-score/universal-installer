package app.pwhs.universalinstaller.presentation.apkmirror

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.network.apkmirror.ApkMirrorSubmissionHistory
import app.pwhs.core.network.apkmirror.ApkMirrorSubmissionRecord
import app.pwhs.core.util.openUriSafely
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorService
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import java.text.DateFormat
import java.util.Date
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkMirrorHistorySheet(
    onDismiss: () -> Unit,
    service: ApkMirrorService = koinInject(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val recordsFlow = remember(context) { ApkMirrorSubmissionHistory.observeRecords(context) }
    val records by recordsFlow.collectAsState(initial = emptyList())
    var isRefreshing by remember { mutableStateOf(false) }

    val refreshPendingStatuses: () -> Unit = {
        if (!isRefreshing && service.isConfigured()) {
            scope.launch {
                isRefreshing = true
                try {
                    val pending = records.filter {
                        it.status == ApkMirrorSubmissionRecord.STATUS_SUBMITTED ||
                            it.status == ApkMirrorSubmissionRecord.STATUS_LIKELY_RECEIVED
                    }
                    val allMd5s = pending.flatMap { it.md5s }.distinct()
                    if (allMd5s.isNotEmpty()) {
                        service.checkUploadable(allMd5s).onSuccess { map ->
                            for (rec in pending) {
                                val items = rec.md5s.mapNotNull { map[it] }
                                val publishedItem = items.firstOrNull { it.isDupeOrSimilar }
                                val blacklistedItem = items.firstOrNull { it.isBlacklisted }
                                when {
                                    publishedItem != null -> {
                                        ApkMirrorSubmissionHistory.updateRecordStatus(
                                            context = context,
                                            recordId = rec.id,
                                            status = ApkMirrorSubmissionRecord.STATUS_PUBLISHED,
                                            link = publishedItem.link,
                                        )
                                    }
                                    blacklistedItem != null -> {
                                        ApkMirrorSubmissionHistory.updateRecordStatus(
                                            context = context,
                                            recordId = rec.id,
                                            status = ApkMirrorSubmissionRecord.STATUS_REJECTED,
                                            statusNote = blacklistedItem.reason,
                                        )
                                    }
                                    else -> {
                                        ApkMirrorSubmissionHistory.updateRecordStatus(
                                            context = context,
                                            recordId = rec.id,
                                            status = rec.status,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    isRefreshing = false
                }
            }
        }
    }

    LaunchedEffect(records.size) {
        if (records.any {
                it.status == ApkMirrorSubmissionRecord.STATUS_SUBMITTED ||
                    it.status == ApkMirrorSubmissionRecord.STATUS_LIKELY_RECEIVED
            }
        ) {
            refreshPendingStatuses()
        }
    }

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
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(app.pwhs.universalinstaller.R.drawable.ic_apkmirror),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(app.pwhs.core.R.string.apkmirror_history_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(app.pwhs.core.R.string.apkmirror_history_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (records.isNotEmpty() && service.isConfigured()) {
                    IconButton(
                        onClick = refreshPendingStatuses,
                        enabled = !isRefreshing,
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(app.pwhs.core.R.string.apkmirror_history_refresh),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (records.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = stringResource(app.pwhs.core.R.string.apkmirror_history_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    items(records, key = { it.id }) { rec ->
                        ApkMirrorHistoryItemCard(
                            record = rec,
                            onOpenLink = { url -> uriHandler.openUriSafely(context, url) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ApkMirrorHistoryItemCard(
    record: ApkMirrorSubmissionRecord,
    onOpenLink: (String) -> Unit,
) {
    val dateStr = remember(record.submittedAtMs) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(record.submittedAtMs))
    }

    val (badgeText, badgeColor, badgeIcon) = when (record.status) {
        ApkMirrorSubmissionRecord.STATUS_PUBLISHED -> Triple(
            stringResource(app.pwhs.core.R.string.apkmirror_status_published),
            Color(0xFF2E7D32),
            Icons.Rounded.CheckCircle,
        )
        ApkMirrorSubmissionRecord.STATUS_REJECTED -> Triple(
            stringResource(app.pwhs.core.R.string.apkmirror_status_rejected),
            MaterialTheme.colorScheme.error,
            Icons.Rounded.ErrorOutline,
        )
        ApkMirrorSubmissionRecord.STATUS_LIKELY_RECEIVED -> Triple(
            stringResource(app.pwhs.core.R.string.apkmirror_status_likely_received),
            Color(0xFFEF6C00),
            Icons.Rounded.Schedule,
        )
        else -> Triple(
            stringResource(app.pwhs.core.R.string.apkmirror_status_pending),
            Color(0xFFEF6C00),
            Icons.Rounded.Schedule,
        )
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (record.versionName.isNotBlank()) {
                        "${record.appName} v${record.versionName}"
                    } else {
                        record.appName
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                        )
                    }
                }
            }

            if (record.packageName.isNotBlank()) {
                Text(
                    text = record.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = dateStr,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            )

            if (!record.statusNote.isNullOrBlank()) {
                Text(
                    text = record.statusNote!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            val url = record.link
            if (!url.isNullOrBlank()) {
                FilledTonalButton(
                    onClick = { onOpenLink(url) },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(app.pwhs.core.R.string.apkmirror_history_view_on_site),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}
