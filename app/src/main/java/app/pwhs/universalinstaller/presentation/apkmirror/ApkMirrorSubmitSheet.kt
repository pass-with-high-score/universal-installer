package app.pwhs.universalinstaller.presentation.apkmirror

import android.util.Patterns
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.util.openUriSafely
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkFileWithHash
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkHashUtils
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorCheckItem
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorPackager
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorService
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorTarget
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorUploadJobState
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorUploadManager
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import timber.log.Timber
import java.io.File
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

internal data class ApkFileStatusRow(
    val fileWithHash: ApkFileWithHash,
    val checkItem: ApkMirrorCheckItem?,
)

internal sealed interface ApkMirrorSubmitState {
    data object NotConfigured : ApkMirrorSubmitState
    data object Preparing : ApkMirrorSubmitState
    data class Checking(val fileCount: Int) : ApkMirrorSubmitState
    data class AlreadyExists(
        val link: String?,
        val rows: List<ApkFileStatusRow>,
    ) : ApkMirrorSubmitState

    data class Blacklisted(
        val reason: String?,
        val rows: List<ApkFileStatusRow>,
    ) : ApkMirrorSubmitState

    data class ReadyToUpload(
        val uploadableFiles: List<File>,
        val rows: List<ApkFileStatusRow>,
    ) : ApkMirrorSubmitState

    data class Uploading(
        val bytesSent: Long,
        val totalBytes: Long,
    ) : ApkMirrorSubmitState

    data class Success(val message: String) : ApkMirrorSubmitState
    data class Error(
        val message: String,
        val link: String? = null,
    ) : ApkMirrorSubmitState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkMirrorSubmitSheet(
    target: ApkMirrorTarget,
    onDismiss: () -> Unit,
    service: ApkMirrorService = koinInject(),
    uploadManager: ApkMirrorUploadManager = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val targetKey = remember(target) { uploadManager.targetKey(target) }
    val allUploads by uploadManager.uploads.collectAsState()
    val trackedJob = allUploads[targetKey]

    var localState by remember(target) {
        mutableStateOf<ApkMirrorSubmitState>(
            if (service.isConfigured()) ApkMirrorSubmitState.Preparing
            else ApkMirrorSubmitState.NotConfigured,
        )
    }
    // Only non-null while owned by this sheet; transferred to uploadManager on startUpload.
    var ownedTempDir by remember(target) { mutableStateOf<File?>(null) }
    var checkAttempt by remember(target) { mutableIntStateOf(0) }

    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var changes by remember { mutableStateOf("") }
    var showHistorySheet by remember { mutableStateOf(false) }

    // Prefill contributor name & email from DataStore.
    LaunchedEffect(Unit) {
        val prefs = runCatching { context.dataStore.data.first() }.getOrNull()
        if (prefs != null) {
            if (fullName.isBlank()) fullName = prefs[PreferencesKeys.APKMIRROR_FULL_NAME].orEmpty()
            if (email.isBlank()) email = prefs[PreferencesKeys.APKMIRROR_EMAIL].orEmpty()
        }
    }

    // Track open state to avoid stacking duplicate sheets from notification taps, and
    // clean up temp files still owned by this sheet when dismissed before starting upload.
    DisposableEffect(targetKey) {
        uploadManager.onSheetOpened(targetKey)
        onDispose {
            uploadManager.onSheetClosed(targetKey)
            ApkMirrorPackager.cleanup(ownedTempDir)
            ownedTempDir = null
        }
    }

    // Step 1: Prepare APKs, compute streaming MD5s, and check uploadability on APKMirror.
    // Skipped if this target already has an active or recently completed background upload.
    LaunchedEffect(target, checkAttempt) {
        if (uploadManager.uploads.value[targetKey] != null) return@LaunchedEffect

        if (!service.isConfigured()) {
            localState = ApkMirrorSubmitState.NotConfigured
            return@LaunchedEffect
        }

        localState = ApkMirrorSubmitState.Preparing
        ApkMirrorPackager.cleanup(ownedTempDir)
        ownedTempDir = null

        val preparedResult = runCatching { ApkMirrorPackager.prepareTarget(context, target) }
        val bundle = preparedResult.getOrElse { err ->
            Timber.w(err, "APKMirror prepareTarget failed")
            localState = ApkMirrorSubmitState.Error(
                message = err.message ?: "Failed to prepare APK files",
            )
            return@LaunchedEffect
        }
        ownedTempDir = bundle.tempDir

        val hashedResult = runCatching {
            withContext(Dispatchers.IO) {
                bundle.files.mapIndexed { idx, file ->
                    ApkFileWithHash(
                        file = file,
                        md5 = ApkHashUtils.computeMd5Hex(file),
                        sizeBytes = file.length(),
                        isBase = idx == 0,
                    )
                }
            }
        }
        val hashedFiles = hashedResult.getOrElse { err ->
            Timber.w(err, "APKMirror MD5 hashing failed")
            ApkMirrorPackager.cleanup(ownedTempDir)
            ownedTempDir = null
            localState = ApkMirrorSubmitState.Error(
                message = err.message ?: "Failed to hash APK files",
            )
            return@LaunchedEffect
        }

        if (app.pwhs.core.network.apkmirror.ApkMirrorSubmissionHistory.isAllSubmitted(context, hashedFiles.map { it.md5 })) {
            ApkMirrorPackager.cleanup(ownedTempDir)
            ownedTempDir = null
            localState = ApkMirrorSubmitState.Success(
                message = context.getString(app.pwhs.core.R.string.apkmirror_already_submitted),
            )
            return@LaunchedEffect
        }

        localState = ApkMirrorSubmitState.Checking(hashedFiles.size)
        val checkResult = service.checkUploadable(hashedFiles.map { it.md5 })
        checkResult.fold(
            onSuccess = { map ->
                val rows = hashedFiles.map { item ->
                    ApkFileStatusRow(fileWithHash = item, checkItem = map[item.md5])
                }
                val baseCheck = rows.firstOrNull()?.checkItem
                val uploadableFiles = rows
                    .filter { it.checkItem?.uploadable == true }
                    .map { it.fileWithHash.file }

                localState = when {
                    baseCheck?.isBlacklisted == true -> {
                        ApkMirrorSubmitState.Blacklisted(reason = baseCheck.reason, rows = rows)
                    }

                    baseCheck?.isDupeOrSimilar == true && uploadableFiles.isEmpty() -> {
                        ApkMirrorSubmitState.AlreadyExists(link = baseCheck.link, rows = rows)
                    }

                    uploadableFiles.isNotEmpty() -> {
                        ApkMirrorSubmitState.ReadyToUpload(
                            uploadableFiles = uploadableFiles,
                            rows = rows,
                        )
                    }

                    rows.any { it.checkItem?.isBlacklisted == true } -> {
                        val reason = rows.firstNotNullOfOrNull { it.checkItem?.reason }
                        ApkMirrorSubmitState.Blacklisted(reason = reason, rows = rows)
                    }

                    rows.any { it.checkItem?.isDupeOrSimilar == true } -> {
                        val link = rows.firstNotNullOfOrNull { it.checkItem?.link }
                        ApkMirrorSubmitState.AlreadyExists(link = link, rows = rows)
                    }

                    else -> {
                        ApkMirrorSubmitState.Error(
                            message = context.getString(app.pwhs.core.R.string.apkmirror_err_not_uploadable),
                        )
                    }
                }
            },
            onFailure = { err ->
                Timber.w(err, "APKMirror checkUploadable failed")
                localState = ApkMirrorSubmitState.Error(
                    message = err.message ?: "Unable to reach APKMirror",
                )
            },
        )
    }

    val effectiveState: ApkMirrorSubmitState = when (trackedJob) {
        is ApkMirrorUploadJobState.Running -> ApkMirrorSubmitState.Uploading(
            bytesSent = trackedJob.bytesSent,
            totalBytes = trackedJob.totalBytes,
        )

        is ApkMirrorUploadJobState.Succeeded -> ApkMirrorSubmitState.Success(
            if (trackedJob.likelyReceivedOnTimeout) {
                context.getString(app.pwhs.core.R.string.apkmirror_upload_timeout_likely_received)
            } else {
                trackedJob.message
            }
        )
        is ApkMirrorUploadJobState.Failed -> ApkMirrorSubmitState.Error(trackedJob.message, trackedJob.link)
        null -> localState
    }

    val isEmailValid = remember(email) {
        val trimmed = email.trim()
        trimmed.isNotEmpty() && Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()
    }

    val dismissCleanly: () -> Unit = {
        uploadManager.clearFinished(targetKey)
        onDismiss()
    }

    val startUpload: () -> Unit = {
        val ready = localState as? ApkMirrorSubmitState.ReadyToUpload
        if (ready != null && fullName.isNotBlank() && isEmailValid) {
            scope.launch {
                runCatching {
                    context.dataStore.edit { prefs ->
                        prefs[PreferencesKeys.APKMIRROR_FULL_NAME] = fullName.trim()
                        prefs[PreferencesKeys.APKMIRROR_EMAIL] = email.trim()
                    }
                }
            }
            // Transfer tempDir ownership to uploadManager so background upload owns cleanup.
            val handoffTempDir = ownedTempDir
            ownedTempDir = null
            uploadManager.startUpload(
                target = target,
                apkFiles = ready.uploadableFiles,
                tempDir = handoffTempDir,
                fullName = fullName.trim(),
                email = email.trim(),
                changes = changes.trim().ifBlank { null },
                uploadableMd5s = ready.rows
                    .filter { it.checkItem?.uploadable == true }
                    .map { it.fileWithHash.md5 },
                context = context.applicationContext,
            )
        }
    }

    AppModalBottomSheet(
        onDismissRequest = dismissCleanly,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.layout.Box(modifier = Modifier.weight(1f)) {
                    ApkMirrorSheetHeader(target = target)
                }
                androidx.compose.material3.IconButton(onClick = { showHistorySheet = true }) {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = androidx.compose.ui.res.stringResource(app.pwhs.core.R.string.apkmirror_history_title),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            when (val state = effectiveState) {
                is ApkMirrorSubmitState.NotConfigured -> {
                    ApkMirrorNotConfiguredBody(onClose = dismissCleanly)
                }

                is ApkMirrorSubmitState.Preparing -> {
                    ApkMirrorLoadingBody(isChecking = false, fileCount = 0)
                }

                is ApkMirrorSubmitState.Checking -> {
                    ApkMirrorLoadingBody(isChecking = true, fileCount = state.fileCount)
                }

                is ApkMirrorSubmitState.AlreadyExists -> {
                    ApkMirrorAlreadyExistsBody(
                        link = state.link,
                        rows = state.rows,
                        onOpenLink = { url -> context.openUriSafely(url) },
                        onClose = dismissCleanly,
                    )
                }

                is ApkMirrorSubmitState.Blacklisted -> {
                    ApkMirrorBlacklistedBody(
                        reason = state.reason,
                        rows = state.rows,
                        onClose = dismissCleanly,
                    )
                }

                is ApkMirrorSubmitState.ReadyToUpload -> {
                    ApkMirrorReadyFormBody(
                        rows = state.rows,
                        fullName = fullName,
                        onFullNameChange = { fullName = it },
                        email = email,
                        onEmailChange = { email = it },
                        isEmailValid = isEmailValid,
                        changes = changes,
                        onChangesChange = { changes = it },
                        onCancel = dismissCleanly,
                        onConfirmUpload = startUpload,
                    )
                }

                is ApkMirrorSubmitState.Uploading -> {
                    ApkMirrorUploadingBody(
                        bytesSent = state.bytesSent,
                        totalBytes = state.totalBytes,
                        onCancelUpload = {
                            uploadManager.cancelUpload(targetKey)
                            onDismiss()
                        },
                        onRunInBackground = onDismiss,
                    )
                }

                is ApkMirrorSubmitState.Success -> {
                    ApkMirrorSuccessBody(
                        message = state.message,
                        onDone = dismissCleanly,
                    )
                }

                is ApkMirrorSubmitState.Error -> {
                    ApkMirrorErrorBody(
                        message = state.message,
                        link = state.link,
                        canRetry = state.link.isNullOrBlank(),
                        onOpenLink = { url -> context.openUriSafely(url) },
                        onRetry = {
                            uploadManager.clearFinished(targetKey)
                            checkAttempt++
                        },
                        onClose = dismissCleanly,
                    )
                }
            }
        }
    }

    if (showHistorySheet) {
        ApkMirrorHistorySheet(
            onDismiss = { showHistorySheet = false },
            service = service,
        )
    }
}
