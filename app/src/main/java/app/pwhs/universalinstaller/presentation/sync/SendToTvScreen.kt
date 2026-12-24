package app.pwhs.universalinstaller.presentation.sync

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.install.util.PackageFileFilter
import app.pwhs.universalinstaller.util.extension.getDisplayName
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SendToTvScreen(
    initialPackageUri: Uri? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingUri by remember(initialPackageUri) { mutableStateOf(initialPackageUri) }
    val pendingFileName = remember(pendingUri) {
        pendingUri?.let { context.contentResolver.getDisplayName(it) }
    }

    var scanned by rememberSaveable { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var uploadJob by remember { mutableStateOf<Job?>(null) }
    var uploadProgress by remember { mutableIntStateOf(0) }
    var uploadBytes by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var uploadSpeed by remember { mutableLongStateOf(0L) }
    var uploadEta by remember { mutableStateOf<Long?>(null) }
    var currentFileName by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSuccess by remember { mutableStateOf(false) }

    var showManualDialog by rememberSaveable { mutableStateOf(false) }
    var isConnectingManual by remember { mutableStateOf(false) }
    var manualError by remember { mutableStateOf<String?>(null) }
    var savedTvIp by rememberSaveable { mutableStateOf("") }
    val discoveredTvs by remember { TvDiscovery.discover(context) }.collectAsState(initial = emptyList())

    fun connectToTv(rawInput: String, isFromQr: Boolean = false) {
        val trimmed = rawInput.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val hostPart = trimmed.substringBefore("/").substringBefore("?")
        val resolvedIp = if (hostPart.length in 4..6 && hostPart.all { it.isLetter() }) {
            app.pwhs.core.receiver.IpEncoder.decode(hostPart, app.pwhs.core.receiver.LanAddress.siteLocalIpv4()) ?: hostPart
        } else hostPart

        val host: String
        val port: Int
        if (resolvedIp.contains(":")) {
            host = resolvedIp.substringBefore(":")
            port = resolvedIp.substringAfter(":").toIntOrNull() ?: 8787
        } else {
            host = resolvedIp
            port = 8787
        }

        val isValidHost = android.util.Patterns.IP_ADDRESS.matcher(host).matches() ||
            host == "localhost" ||
            host.endsWith(".local")

        if (host.isBlank() || !isValidHost || port !in 1..65535) {
            val err = context.getString(R.string.tv_sync_error_invalid_input)
            if (isFromQr) Toast.makeText(context, err, Toast.LENGTH_SHORT).show() else manualError = err
            return
        }

        if (!isFromQr) {
            isConnectingManual = true
            manualError = null
        }

        scope.launch {
            val result = TvConnectionHelper.probeTvTarget(resolvedIp, host, port)
            if (!isFromQr) isConnectingManual = false

            if (result != null) {
                savedTvIp = result.savedIp
                scanned = result.targetUrl
                errorMessage = null
                isSuccess = false
                showManualDialog = false
            } else {
                val err = context.getString(R.string.tv_sync_error_connect_failed)
                if (isFromQr) Toast.makeText(context, err, Toast.LENGTH_SHORT).show() else manualError = err
            }
        }
    }

    val launchQrScanner = rememberQrScanner(
        onScanned = { contents -> connectToTv(contents, isFromQr = true) },
        onError = { error -> Toast.makeText(context, error, Toast.LENGTH_SHORT).show() },
    )

    val onApkPicked: (Uri?) -> Unit = { uri ->
        val target = scanned
        if (uri != null && target != null) {
            val name = context.contentResolver.getDisplayName(uri)
            if (!PackageFileFilter.isSupportedPackage(context, uri, name)) {
                Toast.makeText(
                    context,
                    context.getString(R.string.install_unsupported_file),
                    Toast.LENGTH_LONG,
                ).show()
            } else {
                currentFileName = name
                uploading = true
                uploadProgress = 0
                uploadBytes = null
                uploadSpeed = 0L
                uploadEta = null
                errorMessage = null
                isSuccess = false

                uploadJob?.cancel()
                uploadJob = scope.launch {
                    val estimator = app.pwhs.core.util.TransferEstimator()
                    val result = TvUploadClient.upload(context, target, uri, name) { copied, total, pct ->
                        val est = estimator.update(copied, total)
                        uploadProgress = pct
                        uploadBytes = Pair(copied, total)
                        uploadSpeed = est.speedBytesPerSec
                        uploadEta = est.etaSeconds
                    }
                    uploading = false
                    uploadJob = null
                    when (result) {
                        is TvUploadClient.Result.Success -> isSuccess = true
                        is TvUploadClient.Result.Cancelled -> {
                            currentFileName = null
                            uploadProgress = 0
                            uploadBytes = null
                            uploadSpeed = 0L
                            uploadEta = null
                        }
                        is TvUploadClient.Result.Failure -> errorMessage = result.message
                    }
                }
            }
        }
    }

    // Auto-upload pre-selected package from Manage tab as soon as TV connects.
    LaunchedEffect(scanned, pendingUri) {
        val uriToSend = pendingUri
        if (scanned != null && uriToSend != null && !uploading && !isSuccess) {
            pendingUri = null
            onApkPicked(uriToSend)
        }
    }

    val apkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), onApkPicked)
    val fallbackApkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), onApkPicked)

    val safeLaunchApkPicker = {
        val launched = runCatching { apkLauncher.launch(PackageFileFilter.PACKAGE_MIME_TYPES) }.isSuccess
        if (!launched) {
            val fallbackLaunched = runCatching {
                fallbackApkLauncher.launch("application/vnd.android.package-archive")
            }.isSuccess
            if (!fallbackLaunched) {
                Toast.makeText(context, context.getString(R.string.error_no_file_picker), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun cancelUpload() {
        uploadJob?.cancel()
        uploadJob = null
        uploading = false
        currentFileName = null
        uploadProgress = 0
        uploadBytes = null
        uploadSpeed = 0L
        uploadEta = null
    }

    fun disconnect() {
        uploadJob?.cancel()
        uploadJob = null
        val currentTarget = scanned
        if (currentTarget != null) {
            scope.launch { TvConnectionHelper.notifyDisconnect(currentTarget) }
        }
        scanned = null
        uploading = false
        errorMessage = null
        isSuccess = false
        currentFileName = null
        uploadProgress = 0
        uploadBytes = null
        uploadSpeed = 0L
        uploadEta = null
    }

    LaunchedEffect(scanned) {
        val target = scanned ?: return@LaunchedEffect
        val parsed = runCatching { Uri.parse(target) }.getOrNull() ?: return@LaunchedEffect
        val host = parsed.host
        if (host.isNullOrBlank()) return@LaunchedEffect
        val port = parsed.port.takeIf { it > 0 } ?: 8787
        val pingUrl = "http://$host:$port/ping"

        while (isActive) {
            if (TvConnectionHelper.isRemoteDisconnected(pingUrl)) {
                scanned = null
                uploading = false
                errorMessage = null
                isSuccess = false
                currentFileName = null
                uploadProgress = 0
                uploadBytes = null
                uploadSpeed = 0L
                uploadEta = null
                break
            }
            delay(2500)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.tv_sync_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back_cd))
                    }
                },
                actions = {
                    if (scanned != null && !uploading) {
                        IconButton(onClick = { disconnect() }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = stringResource(R.string.tv_sync_btn_disconnect),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (pendingFileName != null && scanned == null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Inventory2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.manage_send_tv_queued_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = pendingFileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item { TvSyncHeroSection(isConnected = scanned != null) }

            item {
                AnimatedContent(
                    targetState = when {
                        scanned == null -> TvScreenMode.Scan
                        uploading -> TvScreenMode.Uploading
                        errorMessage != null -> TvScreenMode.Error
                        else -> TvScreenMode.Connected
                    },
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(220, delayMillis = 50)) +
                            slideInVertically(animationSpec = tween(250)) { it / 8 })
                            .togetherWith(
                                fadeOut(animationSpec = tween(150)) +
                                    slideOutVertically(animationSpec = tween(150)) { -it / 8 },
                            )
                    },
                    label = "TvSyncModeTransition",
                ) { mode ->
                    when (mode) {
                        TvScreenMode.Scan -> {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                TvDiscoveredDevicesSection(
                                    devices = discoveredTvs,
                                    isSearching = true,
                                    onSelectTv = { tv -> connectToTv("${tv.host}:${tv.port}", isFromQr = true) },
                                )
                                OutlinedButton(
                                    onClick = {
                                        manualError = null
                                        showManualDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Icon(Icons.Rounded.Pin, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        stringResource(R.string.tv_sync_btn_enter_code),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                TextButton(onClick = launchQrScanner, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.tv_sync_btn_scan), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        TvScreenMode.Connected -> {
                            val host = scanned?.let { Uri.parse(it).host } ?: "Android TV"
                            Column(
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                TvConnectedDeviceCard(host = host, onDisconnect = { disconnect() })
                                TvFileDropzoneCard(onPickApk = safeLaunchApkPicker)
                                OutlinedButton(
                                    onClick = launchQrScanner,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.tv_sync_btn_rescan))
                                }
                            }
                        }

                        TvScreenMode.Uploading -> {
                            TvUploadingProgressCard(
                                fileName = currentFileName ?: "application.apk",
                                progress = uploadProgress,
                                bytes = uploadBytes,
                                speedBytesPerSec = uploadSpeed,
                                etaSeconds = uploadEta,
                                onCancel = { cancelUpload() },
                            )
                        }

                        TvScreenMode.Success -> Unit

                        TvScreenMode.Error -> {
                            val host = scanned?.let { Uri.parse(it).host } ?: "Android TV"
                            Column(
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                TvConnectedDeviceCard(host = host, onDisconnect = { disconnect() })
                                TvErrorCard(
                                    error = errorMessage ?: "Upload failed",
                                    onRetry = {
                                        errorMessage = null
                                        safeLaunchApkPicker()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isSuccess && scanned != null) {
        val dismissSuccess = {
            isSuccess = false
            errorMessage = null
            currentFileName = null
            uploadProgress = 0
            uploadBytes = null
            uploadSpeed = 0L
            uploadEta = null
        }
        Dialog(
            onDismissRequest = dismissSuccess,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            TvUploadSuccessCard(
                fileName = currentFileName ?: "application.apk",
                onSendAnother = {
                    dismissSuccess()
                    safeLaunchApkPicker()
                },
                onDone = dismissSuccess,
            )
        }
    }

    if (showManualDialog) {
        ManualConnectDialog(
            initialIp = savedTvIp,
            isConnecting = isConnectingManual,
            errorMessage = manualError,
            onDismiss = {
                if (!isConnectingManual) {
                    showManualDialog = false
                    manualError = null
                }
            },
            onConnect = { ip -> connectToTv(ip) },
        )
    }
}
