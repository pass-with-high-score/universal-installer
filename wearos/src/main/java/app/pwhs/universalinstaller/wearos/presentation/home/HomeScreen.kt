package app.pwhs.universalinstaller.wearos.presentation.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.data.WearApkInfo
import app.pwhs.universalinstaller.wearos.data.WearReceiveState
import app.pwhs.universalinstaller.wearos.presentation.theme.UniversalInstallerTheme
import org.koin.androidx.compose.koinViewModel

@Composable
fun HomeScreen(
    onApkClick: (String) -> Unit,
    onMoreClick: () -> Unit,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val apks by viewModel.apks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val receiveState by viewModel.receiveState.collectAsState()
    val storage by viewModel.storage.collectAsState()
    val queueBytes by viewModel.queueBytes.collectAsState()
    val quickDropState by viewModel.quickDropState.collectAsState()
    val urlDownloadState by viewModel.urlDownloadState.collectAsState()
    var showQuickDrop by remember { mutableStateOf(false) }
    var showUrlDownload by remember { mutableStateOf(false) }

    LaunchedEffect(quickDropState.completedApkId) {
        val apkId = quickDropState.completedApkId ?: return@LaunchedEffect
        showQuickDrop = false
        viewModel.resetQuickDrop()
        onApkClick(apkId)
    }

    LaunchedEffect(urlDownloadState.completedApkId) {
        val apkId = urlDownloadState.completedApkId ?: return@LaunchedEffect
        showUrlDownload = false
        viewModel.resetUrlDownload()
        onApkClick(apkId)
    }

    if (showQuickDrop) {
        WearQuickDropSheet(
            state = quickDropState,
            onResolvePin = viewModel::resolveQuickDrop,
            onDownloadResolved = viewModel::downloadQuickDrop,
            onCancelDownload = viewModel::cancelQuickDropDownload,
            onReset = viewModel::resetQuickDrop,
            onDismiss = {
                viewModel.resetQuickDrop()
                showQuickDrop = false
            },
        )
    } else if (showUrlDownload) {
        WearUrlDownloadSheet(
            state = urlDownloadState,
            onDownload = viewModel::downloadFromUrl,
            onCancelDownload = viewModel::cancelUrlDownload,
            onDismiss = {
                viewModel.resetUrlDownload()
                showUrlDownload = false
            },
        )
    } else {
        HomeScreenContent(
            apks = apks,
            isLoading = isLoading,
            receiveState = receiveState,
            queueBytes = queueBytes,
            freeBytes = storage.freeBytes,
            usedFraction = storage.progress,
            onApkClick = onApkClick,
            onMoreClick = onMoreClick,
            onDelete = viewModel::delete,
            onQuickDropClick = { showQuickDrop = true },
            onUrlDownloadClick = { showUrlDownload = true },
        )
    }
}

@Composable
fun HomeScreenContent(
    apks: List<WearApkInfo>,
    isLoading: Boolean,
    receiveState: WearReceiveState,
    queueBytes: Long,
    freeBytes: Long,
    usedFraction: Float,
    onApkClick: (String) -> Unit,
    onMoreClick: () -> Unit,
    onDelete: (String) -> Unit,
    onQuickDropClick: () -> Unit = {},
    onUrlDownloadClick: () -> Unit = {},
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    val isStorageLow = usedFraction >= 0.85f
    val headerTitle = stringResource(R.string.home_title).let { base ->
        if (apks.isNotEmpty()) "$base · ${apks.size}" else base
    }

    ScreenScaffold(
        scrollState = listState,
        // A persistent destination rather than a list item: the queue can be long and Manage
        // must not sit behind it.
        edgeButton = {
            EdgeButton(onClick = onMoreClick) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_horiz),
                    contentDescription = stringResource(R.string.more_title),
                )
            }
        },
    ) { contentPadding ->
        TransformingLazyColumn(contentPadding = contentPadding, state = listState) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(
                            top = ListHeaderDefaults.minimumTopListContentPadding,
                            bottom = 0.dp
                        ),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(text = headerTitle)
                }
            }

            if (isStorageLow) {
                item {
                    StorageSummary(
                        queueBytes = queueBytes,
                        freeBytes = freeBytes,
                        usedFraction = usedFraction,
                        modifier = Modifier.transformedHeight(this, spec),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .transformedHeight(this, spec),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Top,
                ) {
                    QuickActionButton(
                        iconRes = R.drawable.ic_bolt,
                        label = stringResource(R.string.wear_quick_drop_short),
                        onClick = onQuickDropClick,
                    )
                    QuickActionButton(
                        iconRes = R.drawable.ic_link,
                        label = stringResource(R.string.wear_url_short),
                        onClick = onUrlDownloadClick,
                    )
                }
            }

            if (receiveState !is WearReceiveState.Idle) {
                item {
                    ReceivingCard(
                        state = receiveState,
                        modifier = Modifier.transformedHeight(this, spec),
                    )
                }
            }

            items(apks.size, key = { apks[it].id }) { index ->
                val apk = apks[index]
                ApkListItem(
                    info = apk,
                    onClick = { onApkClick(apk.id) },
                    onDelete = { onDelete(apk.id) },
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            if (apks.isEmpty() && receiveState is WearReceiveState.Idle) {
                item {
                    if (isLoading) {
                        Text(
                            text = stringResource(R.string.loading),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .transformedHeight(this, spec),
                        )
                    } else {
                        HomeEmpty(modifier = Modifier.transformedHeight(this, spec))
                    }
                }
            }

            if (!isStorageLow) {
                item {
                    StorageSummary(
                        queueBytes = queueBytes,
                        freeBytes = freeBytes,
                        usedFraction = usedFraction,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .transformedHeight(this, spec),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickActionButton(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.widthIn(min = 60.dp, max = 80.dp),
    ) {
        FilledTonalIconButton(onClick = onClick) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun previewApk(
    id: String = "sample.apk",
    appName: String = "Watch Face Studio",
    declaresWatchFeature: Boolean = true,
    installedVersionCode: Long? = null,
) = WearApkInfo(
    id = id, fileName = id, appName = appName, packageName = "com.sample.app",
    versionName = "2.1.0", versionCode = 210, minSdk = 30, isBundle = false,
    sizeBytes = 15_000_000L, cachedFilePath = "/nowhere/$id",
    declaresWatchFeature = declaresWatchFeature, installedVersionCode = installedVersionCode,
)

@WearPreviewDevices
@Composable
private fun HomeScreenPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            HomeScreenContent(
                apks = listOf(
                    previewApk(),
                    previewApk(id = "b.apk", appName = "Instagram", declaresWatchFeature = false),
                    previewApk(id = "c.apk", appName = "Tiles Demo", installedVersionCode = 210),
                ),
                isLoading = false,
                receiveState = WearReceiveState.Idle,
                queueBytes = 160_000_000L,
                freeBytes = 5_300_000_000L,
                usedFraction = 0.34f,
                onApkClick = {},
                onMoreClick = {},
                onDelete = {},
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun HomeScreenReceivingPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            HomeScreenContent(
                apks = listOf(previewApk()),
                isLoading = false,
                receiveState = WearReceiveState.Receiving("watchface.apk", 4_000_000, 12_000_000),
                queueBytes = 160_000_000L,
                freeBytes = 5_300_000_000L,
                usedFraction = 0.34f,
                onApkClick = {},
                onMoreClick = {},
                onDelete = {},
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun HomeScreenEmptyPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            HomeScreenContent(emptyList(), false, WearReceiveState.Idle, 0L, 5_300_000_000L, 0.34f, {}, {}, {})
        }
    }
}

@WearPreviewDevices
@Composable
private fun HomeScreenLoadingPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            HomeScreenContent(emptyList(), true, WearReceiveState.Idle, 0L, 5_300_000_000L, 0.34f, {}, {}, {})
        }
    }
}
