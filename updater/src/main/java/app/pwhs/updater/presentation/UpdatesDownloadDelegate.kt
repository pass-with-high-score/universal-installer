package app.pwhs.updater.presentation

import android.content.Context
import android.net.Uri
import app.pwhs.core.data.ApkMetadataReader
import app.pwhs.updater.data.remote.AppDownloader
import app.pwhs.updater.data.repo.AppUpdateRepository
import app.pwhs.updater.domain.model.TrackedApp
import app.pwhs.updater.presentation.util.InstallerUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal class UpdatesDownloadDelegate(
    private val scope: CoroutineScope,
    private val repository: AppUpdateRepository,
    private val downloader: AppDownloader,
    private val uiState: MutableStateFlow<UpdatesUiState>,
    private val tokenResolver: (String) -> String?,
) {
    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private var updateAllJob: Job? = null

    fun cancelDownload(packageName: String) {
        downloadJobs.remove(packageName)?.cancel()
        uiState.update { it.copy(downloadProgressMap = it.downloadProgressMap - packageName) }
    }

    fun downloadAndInstall(
        context: Context,
        app: TrackedApp,
        apiToken: String? = null,
        onComplete: (() -> Unit)? = null,
    ) {
        val downloadUrl = app.latestDownloadUrl ?: return
        if (downloadJobs[app.packageName]?.isActive == true) return
        val token = apiToken?.takeIf { it.isNotBlank() } ?: tokenResolver(app.sourceUrl)

        val job = scope.launch {
            uiState.update {
                it.copy(
                    downloadProgressMap = it.downloadProgressMap +
                        (app.packageName to AppDownloadProgress(packageName = app.packageName)),
                )
            }
            try {
                val downloadResult = downloader.downloadApk(
                    downloadUrl = downloadUrl,
                    packageName = app.packageName,
                    versionName = app.latestVersionName ?: "latest",
                    apiToken = token,
                    onProgress = { written, total, speed, eta ->
                        val fraction = if (total > 0) (written.toFloat() / total).coerceIn(0f, 1f) else 0f
                        val progress = AppDownloadProgress(
                            packageName = app.packageName,
                            progress = fraction,
                            bytesDownloaded = written,
                            totalBytes = total,
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                        )
                        uiState.update {
                            it.copy(downloadProgressMap = it.downloadProgressMap + (app.packageName to progress))
                        }
                    },
                )

                val apkFile = downloadResult.getOrNull()
                if (apkFile != null && apkFile.exists()) {
                    handleDownloadedApk(context, app, apkFile, onComplete)
                } else {
                    uiState.update { it.copy(error = "Download failed") }
                }
            } catch (_: CancellationException) {
                // User cancelled or replaced job; clean up state silently
            } catch (e: Exception) {
                Timber.e(e, "Download and install failed for ${app.packageName}")
                uiState.update { it.copy(error = e.message ?: "Download failed") }
            } finally {
                downloadJobs.remove(app.packageName)
                uiState.update { it.copy(downloadProgressMap = it.downloadProgressMap - app.packageName) }
            }
        }
        downloadJobs[app.packageName] = job
    }

    fun updateAll(context: Context, apiToken: String? = null) {
        val appsToUpdate = uiState.value.trackedApps.filter { it.hasUpdate && !it.latestDownloadUrl.isNullOrBlank() }
        if (appsToUpdate.isEmpty() || uiState.value.isUpdatingAll) return

        updateAllJob?.cancel()
        updateAllJob = scope.launch {
            uiState.update { it.copy(isUpdatingAll = true) }
            try {
                for (app in appsToUpdate) {
                    val downloadUrl = app.latestDownloadUrl ?: continue
                    val token = apiToken?.takeIf { it.isNotBlank() } ?: tokenResolver(app.sourceUrl)
                    uiState.update {
                        it.copy(
                            downloadProgressMap = it.downloadProgressMap +
                                (app.packageName to AppDownloadProgress(packageName = app.packageName)),
                        )
                    }

                    try {
                        val result = downloader.downloadApk(
                            downloadUrl = downloadUrl,
                            packageName = app.packageName,
                            versionName = app.latestVersionName ?: "latest",
                            apiToken = token,
                            onProgress = { written, total, speed, eta ->
                                val fraction = if (total > 0) (written.toFloat() / total).coerceIn(0f, 1f) else 0f
                                val progress = AppDownloadProgress(
                                    packageName = app.packageName,
                                    progress = fraction,
                                    bytesDownloaded = written,
                                    totalBytes = total,
                                    speedBytesPerSec = speed,
                                    etaSeconds = eta,
                                )
                                uiState.update {
                                    it.copy(downloadProgressMap = it.downloadProgressMap + (app.packageName to progress))
                                }
                            },
                        )

                        val apkFile = result.getOrNull()
                        if (apkFile != null && apkFile.exists()) {
                            handleDownloadedApk(context, app, apkFile)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.e(e, "Batch update failed for ${app.packageName}")
                    } finally {
                        uiState.update { it.copy(downloadProgressMap = it.downloadProgressMap - app.packageName) }
                    }
                }
            } catch (_: CancellationException) {
                // Batch update cancelled
            } finally {
                uiState.update { it.copy(isUpdatingAll = false) }
            }
        }
    }

    private suspend fun handleDownloadedApk(
        context: Context,
        app: TrackedApp,
        apkFile: File,
        onComplete: (() -> Unit)? = null,
    ) {
        val metadataReader = ApkMetadataReader(context)
        val metadata = metadataReader.readMetadata(Uri.fromFile(apkFile), isBundle = false)
        if (metadata != null && metadata.packageName.isNotBlank()) {
            val realPkg = metadata.packageName
            val realName = metadata.appName.ifBlank { app.appName }
            if (app.packageName != realPkg) {
                repository.removeTrackedApp(app.packageName)
                val updatedApp = app.copy(packageName = realPkg, appName = realName)
                repository.saveTrackedApp(updatedApp)
            } else if (app.appName != realName) {
                val updatedApp = app.copy(appName = realName)
                repository.saveTrackedApp(updatedApp)
            }
        }
        withContext(Dispatchers.Main) {
            InstallerUtils.launchInstallerForFile(context, apkFile)
            onComplete?.invoke()
        }
    }
}
