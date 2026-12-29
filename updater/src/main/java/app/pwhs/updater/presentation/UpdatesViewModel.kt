package app.pwhs.updater.presentation

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.pwhs.core.R
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.updater.worker.PeriodicUpdateCheckWorker
import app.pwhs.updater.data.remote.AppDownloader
import app.pwhs.updater.data.repo.AppUpdateRepository
import app.pwhs.updater.domain.backup.TrackedAppsBackupHelper
import app.pwhs.updater.domain.model.TrackedApp
import app.pwhs.updater.domain.provider.GitHubReleaseProvider
import app.pwhs.updater.domain.provider.UpdateSourceProvider
import app.pwhs.updater.domain.seed.DefaultAppSeeder
import app.pwhs.updater.domain.usecase.AddTrackedAppUseCase
import app.pwhs.updater.presentation.util.InstalledAppsLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

class UpdatesViewModel(
    private val repository: AppUpdateRepository,
    private val downloader: AppDownloader,
    private val context: Context,
    private val providers: List<UpdateSourceProvider> = listOf(GitHubReleaseProvider()),
) : ViewModel() {

    private val _uiState = MutableStateFlow(UpdatesUiState())
    val uiState: StateFlow<UpdatesUiState> = _uiState.asStateFlow()

    private val _events = Channel<UpdatesUiEvent>(Channel.BUFFERED)
    val events: Flow<UpdatesUiEvent> = _events.receiveAsFlow()

    private val addTrackedAppUseCase = AddTrackedAppUseCase(providers)
    private val downloadDelegate = UpdatesDownloadDelegate(
        scope = viewModelScope,
        repository = repository,
        downloader = downloader,
        uiState = _uiState,
        tokenResolver = ::getTokenForUrl,
    )

    init {
        loadTrackedApps()
        observePreferences()
        observeScheduledWork()
        seedDefaultApps()
    }

    private fun loadTrackedApps() {
        viewModelScope.launch {
            repository.syncInstalledVersions()
            repository.getAllTrackedApps().collect { apps ->
                _uiState.update { state ->
                    val updatedDetail = state.selectedAppForDetail?.let { detail ->
                        apps.firstOrNull { it.packageName == detail.packageName } ?: detail
                    }
                    state.copy(trackedApps = apps, selectedAppForDetail = updatedDetail, isLoading = false)
                }
            }
        }
    }

    fun refreshInstalledVersions() {
        viewModelScope.launch {
            repository.syncInstalledVersions()
        }
    }

    /**
     * On first launch, seed the default tracked app (Universal Installer itself)
     * so users get a self-update mechanism out of the box.
     */
    private fun seedDefaultApps() {
        viewModelScope.launch {
            if (DefaultAppSeeder.isSeeded(context)) return@launch
            val existing = repository.getAllTrackedApps().firstOrNull()
            if (!existing.isNullOrEmpty()) {
                DefaultAppSeeder.markSeeded(context)
                return@launch
            }
            val seedApp = DefaultAppSeeder.defaultSeedApp(context)
            repository.saveTrackedApp(seedApp)
            repository.syncInstalledVersions()
            DefaultAppSeeder.markSeeded(context)
            runCatching {
                repository.checkForUpdate(seedApp.packageName)
            }.onFailure { e ->
                Timber.w(e, "Initial background update check for default seed app failed")
            }
        }
    }

    private fun observePreferences() {
        viewModelScope.launch {
            context.dataStore.data.collect { prefs ->
                val gh = prefs[SharedPrefsKeys.GITHUB_PAT_TOKEN].orEmpty()
                val gl = prefs[SharedPrefsKeys.GITLAB_PAT_TOKEN].orEmpty()
                val cb = prefs[SharedPrefsKeys.CODEBERG_PAT_TOKEN].orEmpty()
                val interval = PeriodicUpdateCheckWorker.parseIntervalHours(
                    prefs[SharedPrefsKeys.UPDATE_CHECK_INTERVAL_HOURS]
                )
                val wifiOnly = prefs[SharedPrefsKeys.UPDATE_CHECK_WIFI_ONLY] ?: false
                val notifications = prefs[SharedPrefsKeys.UPDATE_CHECK_NOTIFICATIONS_ENABLED] ?: true
                val lastCheckAt = prefs[SharedPrefsKeys.UPDATE_CHECK_LAST_SUCCESS_AT] ?: 0L
                _uiState.update {
                    it.copy(
                        githubToken = gh,
                        gitlabToken = gl,
                        codebergToken = cb,
                        autoCheckIntervalHours = interval,
                        autoCheckWifiOnly = wifiOnly,
                        updateNotificationsEnabled = notifications,
                        lastSuccessfulCheckAt = lastCheckAt,
                    )
                }
            }
        }
    }

    private fun observeScheduledWork() {
        viewModelScope.launch {
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkFlow(PeriodicUpdateCheckWorker.WORK_NAME)
                .collect { infos ->
                    val active = infos.firstOrNull {
                        it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
                    }
                    val nextAt = active?.nextScheduleTimeMillis
                        ?.takeIf { it > 0L && it != Long.MAX_VALUE }
                    _uiState.update { it.copy(nextScheduledCheckAt = nextAt) }
                }
        }
    }

    fun showSourceTokensDialog(show: Boolean) {
        _uiState.update { it.copy(showSourceTokensDialog = show) }
    }

    fun showUpdateSettingsDialog(show: Boolean) {
        _uiState.update { it.copy(showUpdateSettingsDialog = show) }
    }

    fun saveUpdateCheckSettings(
        enabled: Boolean,
        intervalHours: Long,
        wifiOnly: Boolean,
        notificationsEnabled: Boolean,
    ) {
        val persistedInterval = if (enabled) intervalHours.coerceAtLeast(6L) else 0L
        viewModelScope.launch {
            context.dataStore.edit { prefs ->
                prefs[SharedPrefsKeys.UPDATE_CHECK_INTERVAL_HOURS] = persistedInterval.toString()
                prefs[SharedPrefsKeys.UPDATE_CHECK_WIFI_ONLY] = wifiOnly
                prefs[SharedPrefsKeys.UPDATE_CHECK_NOTIFICATIONS_ENABLED] = notificationsEnabled
            }
            PeriodicUpdateCheckWorker.syncScheduleFromPreferences(context, replaceExisting = true)
            _uiState.update {
                it.copy(
                    showUpdateSettingsDialog = false,
                    autoCheckIntervalHours = persistedInterval,
                    autoCheckWifiOnly = wifiOnly,
                    updateNotificationsEnabled = notificationsEnabled,
                )
            }
        }
    }

    fun saveSourceTokens(githubToken: String, gitlabToken: String, codebergToken: String) {
        viewModelScope.launch {
            context.dataStore.edit { prefs ->
                prefs[SharedPrefsKeys.GITHUB_PAT_TOKEN] = githubToken
                prefs[SharedPrefsKeys.GITLAB_PAT_TOKEN] = gitlabToken
                prefs[SharedPrefsKeys.CODEBERG_PAT_TOKEN] = codebergToken
            }
            _uiState.update {
                it.copy(
                    showSourceTokensDialog = false,
                    githubToken = githubToken,
                    gitlabToken = gitlabToken,
                    codebergToken = codebergToken,
                )
            }
        }
    }

    fun getTokenForUrl(url: String): String? {
        val state = _uiState.value
        val lower = url.lowercase()
        return when {
            lower.contains("github.com") -> state.githubToken.takeIf { it.isNotBlank() }
            lower.contains("gitlab.com") -> state.gitlabToken.takeIf { it.isNotBlank() }
            lower.contains("codeberg.org") -> state.codebergToken.takeIf { it.isNotBlank() }
            else -> null
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onCategorySelected(category: String?) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun updateAppCategory(packageName: String, category: String?) {
        viewModelScope.launch {
            val app = _uiState.value.trackedApps.firstOrNull { it.packageName == packageName } ?: return@launch
            val updated = app.copy(category = category?.takeIf { it.isNotBlank() })
            repository.saveTrackedApp(updated)
        }
    }

    fun onSortOptionChanged(option: AppSortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun selectAppForDetail(app: TrackedApp?) {
        _uiState.update { it.copy(selectedAppForDetail = app) }
    }

    fun updateTrackedApp(app: TrackedApp) {
        viewModelScope.launch {
            repository.saveTrackedApp(app)
            if (_uiState.value.selectedAppForDetail?.packageName == app.packageName) {
                _uiState.update { it.copy(selectedAppForDetail = app) }
            }
        }
    }

    fun showAddDialog(show: Boolean) {
        _uiState.update { it.copy(showAddDialog = show, error = null) }
    }

    fun showAppPickerDialog(show: Boolean) {
        _uiState.update { it.copy(showAppPickerDialog = show) }
    }

    fun loadInstalledApps(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLoadingInstalledApps = true) }
            val trackedPkgSet = _uiState.value.trackedApps.map { it.packageName }.toSet()
            val appList = InstalledAppsLoader.load(context, trackedPkgSet)
            _uiState.update { it.copy(installedApps = appList, isLoadingInstalledApps = false) }
        }
    }

    fun checkAllUpdates() {
        if (_uiState.value.isChecking) return
        viewModelScope.launch {
            val apps = _uiState.value.trackedApps
            if (apps.isEmpty()) return@launch
            _uiState.update { it.copy(isChecking = true, error = null, checkingProgress = Pair(0, apps.size)) }
            try {
                apps.forEachIndexed { index, app ->
                    _uiState.update {
                        it.copy(
                            checkingProgress = Pair(index + 1, apps.size),
                            checkingPackageNames = setOf(app.packageName),
                        )
                    }
                    val token = getTokenForUrl(app.sourceUrl)
                    runCatching {
                        repository.checkForUpdate(app.packageName, token)
                    }.onFailure { err ->
                        Timber.w(err, "Update check failed for ${app.packageName}")
                    }
                }
                context.dataStore.edit { prefs ->
                    prefs[SharedPrefsKeys.UPDATE_CHECK_LAST_SUCCESS_AT] = System.currentTimeMillis()
                }
                val freshApps = _uiState.value.trackedApps
                val foundCount = freshApps.count { it.hasUpdate }
                val message = if (foundCount > 0) {
                    context.getString(R.string.updates_check_completed_found, foundCount)
                } else {
                    context.getString(R.string.updates_check_completed_none)
                }
                _events.send(UpdatesUiEvent.ShowToast(message))
            } catch (e: Exception) {
                Timber.e(e, "Check all updates failed")
                _uiState.update { it.copy(error = e.message ?: "Failed to check updates") }
            } finally {
                _uiState.update {
                    it.copy(
                        isChecking = false,
                        checkingProgress = null,
                        checkingPackageNames = emptySet(),
                    )
                }
            }
        }
    }

    fun checkSingleUpdate(packageName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(checkingPackageNames = it.checkingPackageNames + packageName) }
            try {
                val app = _uiState.value.trackedApps.firstOrNull { it.packageName == packageName }
                val token = app?.sourceUrl?.let { getTokenForUrl(it) }
                repository.checkForUpdate(packageName, token)
                val updatedApp = _uiState.value.trackedApps.firstOrNull { it.packageName == packageName }
                val message = if (updatedApp?.hasUpdate == true) {
                    context.getString(
                        R.string.updates_check_single_found,
                        updatedApp.appName,
                        updatedApp.latestVersionName.orEmpty(),
                    )
                } else {
                    context.getString(
                        R.string.updates_check_single_none,
                        updatedApp?.appName ?: packageName,
                    )
                }
                _events.send(UpdatesUiEvent.ShowToast(message))
            } catch (e: Exception) {
                Timber.e(e, "Check update failed for $packageName")
            } finally {
                _uiState.update { it.copy(checkingPackageNames = it.checkingPackageNames - packageName) }
            }
        }
    }

    fun addTrackedAppFromUrl(
        context: Context,
        url: String,
        includePrereleases: Boolean = false,
        apiToken: String? = null,
        targetPackageName: String? = null,
        category: String? = null,
        onSuccess: () -> Unit = {},
    ) {
        val effectiveToken = apiToken?.takeIf { it.isNotBlank() } ?: getTokenForUrl(url)
        viewModelScope.launch {
            _uiState.update { it.copy(isAdding = true, error = null) }
            val result = addTrackedAppUseCase.execute(
                context = context,
                url = url,
                includePrereleases = includePrereleases,
                effectiveToken = effectiveToken,
                targetPackageName = targetPackageName,
                category = category,
            )
            result.fold(
                onSuccess = { trackedApp ->
                    repository.saveTrackedApp(trackedApp)
                    _uiState.update { it.copy(isAdding = false, showAddDialog = false, showAppPickerDialog = false) }
                    onSuccess()
                },
                onFailure = { e ->
                    Timber.e(e, "Add tracked app failed for $url")
                    _uiState.update { it.copy(isAdding = false, error = e.message ?: "Failed to add app") }
                },
            )
        }
    }

    fun exportTrackedAppsJson(): String = TrackedAppsBackupHelper.exportToJson(_uiState.value.trackedApps)

    fun importTrackedAppsFromJson(jsonContent: String, onComplete: (Int) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAdding = true) }
            try {
                val imported = TrackedAppsBackupHelper.importFromJson(jsonContent)
                for (app in imported) {
                    repository.saveTrackedApp(app)
                }
                onComplete(imported.size)
            } catch (e: Exception) {
                Timber.e(e, "Import tracked apps failed")
                _uiState.update { it.copy(error = "Failed to import apps: ${e.message}") }
            } finally {
                _uiState.update { it.copy(isAdding = false) }
            }
        }
    }

    fun removeTrackedApp(packageName: String) {
        viewModelScope.launch {
            repository.removeTrackedApp(packageName)
        }
    }

    fun cancelDownload(packageName: String) = downloadDelegate.cancelDownload(packageName)

    fun downloadAndInstall(
        context: Context,
        app: TrackedApp,
        apiToken: String? = null,
        onComplete: (() -> Unit)? = null,
    ) = downloadDelegate.downloadAndInstall(context, app, apiToken, onComplete)

    fun updateAll(context: Context, apiToken: String? = null) = downloadDelegate.updateAll(context, apiToken)
}
