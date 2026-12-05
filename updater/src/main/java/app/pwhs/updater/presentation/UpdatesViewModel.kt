package app.pwhs.updater.presentation

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.R
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.updater.data.local.UpdaterDatabase
import app.pwhs.updater.data.remote.AppDownloader
import app.pwhs.updater.data.repo.AppUpdateRepository
import app.pwhs.updater.domain.backup.TrackedAppsBackupHelper
import app.pwhs.updater.domain.model.TrackedApp
import app.pwhs.updater.domain.provider.GitHubReleaseProvider
import app.pwhs.updater.domain.provider.UpdateSourceProvider
import app.pwhs.updater.domain.radar.CommunityUpdateRadarUseCase
import app.pwhs.updater.domain.seed.DefaultAppSeeder
import app.pwhs.updater.domain.usecase.AddTrackedAppUseCase
import app.pwhs.updater.presentation.util.InstalledAppsLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private val radarUseCase: CommunityUpdateRadarUseCase = CommunityUpdateRadarUseCase(
        context = context,
        trackedAppDao = UpdaterDatabase.getInstance(context).trackedAppDao(),
    ),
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

    private var radarScanJob: Job? = null
    private var hasTriggeredInitialProRadarScan = false

    init {
        loadTrackedApps()
        observePreferencesAndEntitlement()
        seedDefaultApps()
        refreshRadarLocalState()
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
                refreshRadarLocalState()
            }
        }
    }

    fun refreshInstalledVersions() {
        viewModelScope.launch {
            repository.syncInstalledVersions()
            refreshRadarLocalState()
        }
    }

    private fun refreshRadarLocalState() {
        viewModelScope.launch {
            runCatching { radarUseCase.inspectLocalState() }
                .onSuccess { summary ->
                    _uiState.update { state ->
                        state.copy(
                            totalSideloadedCount = summary.totalSideloadedCount,
                            hasRadarProAccess = summary.hasProOrTrialAccess,
                            radarTierMaxApps = summary.maxAllowedForTier,
                        )
                    }
                    if (summary.hasProOrTrialAccess && !hasTriggeredInitialProRadarScan && summary.totalSideloadedCount > 0) {
                        hasTriggeredInitialProRadarScan = true
                        scanCommunityRadar()
                    }
                }
        }
    }

    fun scanCommunityRadar() {
        if (radarScanJob?.isActive == true) return
        radarScanJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningRadar = true) }
            try {
                val summary = radarUseCase.scanSideloadedApps()
                _uiState.update { state ->
                    state.copy(
                        radarUpdates = summary.updates,
                        checkedSideloadedCount = summary.checkedCount,
                        totalSideloadedCount = summary.totalSideloadedCount,
                        hasRadarProAccess = summary.hasProOrTrialAccess,
                        radarTierMaxApps = summary.maxAllowedForTier,
                        hasScannedRadar = true,
                        isScanningRadar = false,
                    )
                }
            } catch (e: Exception) {
                Timber.d(e, "Community radar scan failed silently")
                _uiState.update { it.copy(isScanningRadar = false, hasScannedRadar = true) }
            }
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
            val seedApp = DefaultAppSeeder.defaultSeedApp()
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

    private fun observePreferencesAndEntitlement() {
        viewModelScope.launch {
            context.dataStore.data.collect { prefs ->
                val gh = prefs[SharedPrefsKeys.GITHUB_PAT_TOKEN].orEmpty()
                val gl = prefs[SharedPrefsKeys.GITLAB_PAT_TOKEN].orEmpty()
                val cb = prefs[SharedPrefsKeys.CODEBERG_PAT_TOKEN].orEmpty()
                val hasPro = CommunityUpdateRadarUseCase.hasProOrTrialAccess(prefs)
                val tierMax = CommunityUpdateRadarUseCase.resolveTierMaxApps(hasPro)
                _uiState.update {
                    it.copy(
                        githubToken = gh,
                        gitlabToken = gl,
                        codebergToken = cb,
                        hasRadarProAccess = hasPro,
                        radarTierMaxApps = tierMax,
                    )
                }
                if (hasPro && !hasTriggeredInitialProRadarScan && _uiState.value.totalSideloadedCount > 0) {
                    hasTriggeredInitialProRadarScan = true
                    scanCommunityRadar()
                }
            }
        }
    }

    fun showSourceTokensDialog(show: Boolean) {
        _uiState.update { it.copy(showSourceTokensDialog = show) }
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
        if (_uiState.value.hasRadarProAccess) {
            scanCommunityRadar()
        }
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
