package app.pwhs.universalinstaller.presentation.sync.quickdrop

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pwhs.core.presentation.adaptive.AdaptiveTwoPane
import app.pwhs.core.presentation.adaptive.LocalAdaptiveLayoutInfo
import app.pwhs.universalinstaller.R
import java.io.File

@Composable
fun QuickDropTab(
    onInstallApk: (File) -> Unit,
    onUpgradePro: () -> Unit,
    modifier: Modifier = Modifier,
    initialPackageUri: Uri? = null,
    onConsumeInitialUri: () -> Unit = {},
    viewModel: QuickDropViewModel = viewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current

    val onUriPicked: (Uri?) -> Unit = { uri ->
        if (uri != null) viewModel.sendPackageUri(uri)
    }
    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = onUriPicked,
    )
    val fallbackPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = onUriPicked,
    )
    val launchPackagePicker = {
        val launched = runCatching { openDocLauncher.launch(arrayOf("*/*")) }.isSuccess
        if (!launched) {
            val fallback = runCatching { fallbackPickerLauncher.launch("*/*") }.isSuccess
            if (!fallback) {
                Toast.makeText(
                    context,
                    context.getString(R.string.error_no_file_picker),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    LaunchedEffect(initialPackageUri) {
        val uri = initialPackageUri ?: return@LaunchedEffect
        onConsumeInitialUri()
        viewModel.sendPackageUri(uri)
    }

    LaunchedEffect(uiState.downloadedFile) {
        val file = uiState.downloadedFile ?: return@LaunchedEffect
        onInstallApk(file)
        viewModel.consumeDownloadedFile()
    }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.clearToast()
    }

    val sendCard: @Composable () -> Unit = {
        QuickDropSendCard(
            uiState = uiState,
            onPickPackage = launchPackagePicker,
            onCancelDrop = viewModel::cancelActiveDrop,
            onUpgradePro = onUpgradePro,
            onPinCopied = {
                Toast.makeText(context, context.getString(R.string.quick_drop_pin_copied), Toast.LENGTH_SHORT).show()
            },
        )
    }
    val receiveCard: @Composable () -> Unit = {
        QuickDropReceiveCard(
            uiState = uiState,
            onPinInputChanged = viewModel::onPinInputChanged,
            onResolvePin = viewModel::resolvePin,
            onDownloadAndInstall = viewModel::downloadResolvedDrop,
            onClearResolved = viewModel::clearResolvedDrop,
        )
    }
    val historyCard: @Composable () -> Unit = {
        QuickDropHistoryCard(
            items = uiState.recentDrops,
            deletingDropIds = uiState.deletingDropIds,
            onCopyPin = {
                Toast.makeText(context, context.getString(R.string.quick_drop_pin_copied), Toast.LENGTH_SHORT).show()
            },
            onDeleteItem = viewModel::deleteHistoryDrop,
            onClearExpired = viewModel::clearExpiredHistory,
        )
    }

    if (adaptiveInfo.useTwoPane) {
        AdaptiveTwoPane(
            firstWeight = 0.5f,
            modifier = modifier.fillMaxSize(),
            first = {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "qd_hero") { QuickDropHeroBanner() }
                    item(key = "qd_send") { sendCard() }
                    if (uiState.recentDrops.isNotEmpty()) {
                        item(key = "qd_history") { historyCard() }
                    }
                }
            },
            second = {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 20.dp, top = 16.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "qd_receive") { receiveCard() }
                }
            },
        )
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "qd_hero") { QuickDropHeroBanner() }
            item(key = "qd_send") { sendCard() }
            if (uiState.recentDrops.isNotEmpty()) {
                item(key = "qd_history") { historyCard() }
            }
            item(key = "qd_receive") { receiveCard() }
        }
    }
}

@Composable
private fun QuickDropHeroBanner() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.quick_drop_hero_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.quick_drop_hero_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
