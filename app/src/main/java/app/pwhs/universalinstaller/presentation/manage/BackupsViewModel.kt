@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.pwhs.universalinstaller.presentation.manage

import android.app.Application
import android.os.Environment
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.presentation.manage.util.BackupRetentionHelper
import app.pwhs.universalinstaller.presentation.manage.util.BackupsScannerHelper
import app.pwhs.universalinstaller.presentation.manage.util.BackupVersionStatus
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class BackupFile(
    val file: File,
    val contentUri: android.net.Uri? = null,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isSplitBundle: Boolean,
    val packageName: String? = null,
    val versionName: String? = null,
    val versionCode: Long = 0L,
    val versionStatus: BackupVersionStatus = BackupVersionStatus.Unknown,
)

data class BackupsUiState(
    val files: List<BackupFile> = emptyList(),
    val totalBytes: Long = 0L,
    val isLoading: Boolean = true,
    val extractorOutputPath: String = "",
    val extractorFilenameTemplate: String = "{name}-{version}",
    /** "apks" (default) or "xapk" — container for apps that have split APKs. */
    val extractorSplitFormat: String = "apks",
    val extractorIncludeObb: Boolean = false,
    /** 0 = keep all versions; N > 0 = keep latest N per package. */
    val maxVersionsPerPkg: Int = 0,
    val oldBackupsCount: Int = 0,
    val oldBackupsBytes: Long = 0L,
)

class BackupsViewModel(
    private val application: Application,
) : ViewModel() {

    private val dataStore = application.dataStore
    private val _filesState = MutableStateFlow<List<BackupFile>>(emptyList())
    private val _isLoading = MutableStateFlow(true)

    private data class ExtractorPrefs(
        val path: String,
        val template: String,
        val splitFormat: String,
        val includeObb: Boolean,
        val maxVersionsPerPkg: Int,
    )

    private val _extractorPrefs = dataStore.data.map { prefs ->
        ExtractorPrefs(
            path = prefs[PreferencesKeys.APK_EXTRACTOR_OUTPUT_PATH] ?: "",
            template = prefs[PreferencesKeys.APK_EXTRACTOR_FILENAME_TEMPLATE] ?: "{name}-{version}",
            splitFormat = prefs[PreferencesKeys.APK_EXTRACTOR_SPLIT_FORMAT] ?: "apks",
            includeObb = prefs[PreferencesKeys.APK_EXTRACTOR_INCLUDE_OBB] ?: false,
            maxVersionsPerPkg = prefs[PreferencesKeys.BACKUP_MAX_VERSIONS_PER_PKG] ?: 0,
        )
    }

    val uiState: StateFlow<BackupsUiState> = combine(
        _filesState,
        _isLoading,
        _extractorPrefs,
    ) { files, loading, prefs ->
        val effectiveKeep = if (prefs.maxVersionsPerPkg > 0) prefs.maxVersionsPerPkg else 1
        val oldFiles = BackupRetentionHelper.findOldBackupsToDelete(files, effectiveKeep)
        BackupsUiState(
            files = files,
            totalBytes = files.sumOf { it.sizeBytes },
            isLoading = loading,
            extractorOutputPath = prefs.path,
            extractorFilenameTemplate = prefs.template,
            extractorSplitFormat = prefs.splitFormat,
            extractorIncludeObb = prefs.includeObb,
            maxVersionsPerPkg = prefs.maxVersionsPerPkg,
            oldBackupsCount = oldFiles.size,
            oldBackupsBytes = oldFiles.sumOf { it.sizeBytes },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BackupsUiState())

    init {
        refresh()
    }

    val backupsDir: File
        get() = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "UniversalInstaller/Extracted",
        )

    private suspend fun resolveScanDir(): File {
        val customPath = runCatching {
            dataStore.data.first()[PreferencesKeys.APK_EXTRACTOR_OUTPUT_PATH]
        }.getOrNull()
        if (!customPath.isNullOrBlank() && customPath.startsWith("/")) {
            val customDir = File(customPath)
            if (customDir.exists() && customDir.isDirectory) return customDir
        }
        return backupsDir
    }

    fun refresh() {
        viewModelScope.launch {
            _isLoading.value = true
            val initialFiles = withContext(Dispatchers.IO) {
                val customPath = runCatching {
                    dataStore.data.first()[PreferencesKeys.APK_EXTRACTOR_OUTPUT_PATH]
                }.getOrNull().orEmpty()
                BackupsScannerHelper.scanBackups(
                    context = application,
                    customPath = customPath,
                    defaultDir = backupsDir,
                    apkExtensions = apkExtensions,
                    splitExtensions = splitExtensions,
                )
            }
            _filesState.value = initialFiles
            _isLoading.value = false

            if (initialFiles.isNotEmpty()) {
                val enriched = withContext(Dispatchers.IO) {
                    val installedCache = mutableMapOf<String, Long?>()
                    initialFiles.map { item ->
                        if (!item.file.exists() || !item.file.canRead()) {
                            return@map item
                        }
                        val meta = runCatching {
                            BackupRetentionHelper.readMetadataCached(
                                context = application,
                                file = item.file,
                                isSplitBundle = item.isSplitBundle,
                            )
                        }.getOrNull()
                        if (meta == null) {
                            item
                        } else {
                            val installedCode = installedCache.getOrPut(meta.packageName) {
                                BackupRetentionHelper.getInstalledVersionCode(application, meta.packageName)
                            }
                            item.copy(
                                packageName = meta.packageName,
                                versionName = meta.versionName,
                                versionCode = meta.versionCode,
                                versionStatus = BackupRetentionHelper.compareWithInstalled(
                                    backupVersionCode = meta.versionCode,
                                    installedVersionCode = installedCode,
                                ),
                            )
                        }
                    }
                }
                _filesState.value = enriched
            }
        }
    }

    fun setExtractorOutputPath(path: String) {
        viewModelScope.launch {
            if (path.startsWith("content://")) {
                runCatching {
                    application.contentResolver.takePersistableUriPermission(
                        android.net.Uri.parse(path),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
            }
            dataStore.edit { prefs -> prefs[PreferencesKeys.APK_EXTRACTOR_OUTPUT_PATH] = path }
            refresh()
        }
    }

    fun setExtractorFilenameTemplate(template: String) {
        viewModelScope.launch {
            dataStore.edit { prefs -> prefs[PreferencesKeys.APK_EXTRACTOR_FILENAME_TEMPLATE] = template }
        }
    }

    fun setExtractorSplitFormat(format: String) {
        viewModelScope.launch {
            dataStore.edit { prefs -> prefs[PreferencesKeys.APK_EXTRACTOR_SPLIT_FORMAT] = format }
        }
    }

    fun setExtractorIncludeObb(enabled: Boolean) {
        viewModelScope.launch {
            dataStore.edit { prefs -> prefs[PreferencesKeys.APK_EXTRACTOR_INCLUDE_OBB] = enabled }
        }
    }

    fun setMaxVersionsPerPkg(max: Int) {
        viewModelScope.launch {
            dataStore.edit { prefs -> prefs[PreferencesKeys.BACKUP_MAX_VERSIONS_PER_PKG] = max.coerceAtLeast(0) }
        }
    }

    fun cleanOldVersions() {
        viewModelScope.launch {
            val keep = uiState.value.maxVersionsPerPkg.let { if (it > 0) it else 1 }
            val toDelete = BackupRetentionHelper.findOldBackupsToDelete(_filesState.value, keep)
            if (toDelete.isEmpty()) return@launch
            withContext(Dispatchers.IO) {
                toDelete.forEach { BackupsScannerHelper.deleteBackup(application, it) }
            }
            refresh()
        }
    }

    fun delete(backup: BackupFile) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { BackupsScannerHelper.deleteBackup(application, backup) }
            refresh()
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                _filesState.value.forEach { BackupsScannerHelper.deleteBackup(application, it) }
            }
            refresh()
        }
    }

    private companion object {
        val apkExtensions = setOf("apk", "apks", "xapk", "apkm")
        val splitExtensions = setOf("apks", "xapk", "apkm")
    }
}
