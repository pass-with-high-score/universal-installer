package app.pwhs.universalinstaller.di

import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import app.pwhs.universalinstaller.BuildConfig
import app.pwhs.universalinstaller.data.local.AppDatabase
import app.pwhs.core.domain.scanner.DefaultSecurityPreferencesDataSource
import app.pwhs.core.domain.scanner.ScannerProviderId
import app.pwhs.core.domain.scanner.SecurityPreferencesDataSource
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.domain.scanner.impl.MockSecurityScanner
import app.pwhs.core.domain.scanner.impl.OfflineStaticScanner
import app.pwhs.core.domain.scanner.impl.VirusDetecScanner
import app.pwhs.core.domain.scanner.impl.VirusTotalScanner
import app.pwhs.core.network.DeviceIdProvider
import app.pwhs.core.network.VirusTotalService
import app.pwhs.universalinstaller.presentation.setting.virustotal.VirusTotalSettingViewModel
import app.pwhs.universalinstaller.data.remote.PackageDownloadService
import app.pwhs.universalinstaller.data.remote.VirusTotalNotifier
import app.pwhs.universalinstaller.data.remote.VirusDetecService
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorService
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorUploadManager
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorUploadNotifier
import app.pwhs.universalinstaller.data.repository.SessionDataRepositoryImpl
import app.pwhs.universalinstaller.domain.repository.SessionDataRepository
import app.pwhs.universalinstaller.presentation.download.DownloadHistoryViewModel
import app.pwhs.universalinstaller.presentation.manage.BackupsViewModel
import app.pwhs.universalinstaller.presentation.manage.inspector.AppInspectorViewModel
import app.pwhs.universalinstaller.presentation.manage.permissions.AppPermissionsViewModel
import app.pwhs.universalinstaller.presentation.install.InstallProgressNotifier
import app.pwhs.universalinstaller.presentation.install.InstallViewModel
import app.pwhs.universalinstaller.presentation.setting.SettingViewModel
import app.pwhs.universalinstaller.presentation.sync.SyncViewModel
import app.pwhs.universalinstaller.presentation.manage.ManageViewModel
import app.pwhs.universalinstaller.presentation.manage.logs.UninstallLogsViewModel
import app.pwhs.universalinstaller.presentation.setting.backup.BackupViewModel
import app.pwhs.universalinstaller.presentation.setting.security.SecurityViewModel
import app.pwhs.universalinstaller.presentation.stats.StatsViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import ru.solrudev.ackpine.installer.PackageInstaller
import ru.solrudev.ackpine.uninstaller.PackageUninstaller
import timber.log.Timber

val appModule = module {
    // Process-scoped coroutine scope for work that must outlive any single activity/VM —
    // e.g. installs that the user backgrounded from DialogInstallActivity. SupervisorJob so
    // one failed install doesn't poison the scope.
    single<CoroutineScope>(qualifier = org.koin.core.qualifier.named("appScope")) {
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
    single { PackageInstaller.getInstance(get()) }
    single { PackageUninstaller.getInstance(get()) }
    factory { (handle: SavedStateHandle) -> SessionDataRepositoryImpl(handle) }
    singleOf(::SessionDataRepositoryImpl) { bind<SessionDataRepository>() }

    // Room
    single {
        Room.databaseBuilder(get(), AppDatabase::class.java, "universal_installer.db")
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
            )
            .build()
    }
    single { get<AppDatabase>().installHistoryDao() }
    single { get<AppDatabase>().uninstallLogDao() }
    single { get<AppDatabase>().downloadHistoryDao() }

    // Ktor HttpClient. Uploads to VirusTotal can take minutes on slow connections, so we bump
    // the request timeout well past Ktor's default and leave the socket/connect timeouts sane.
    single {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                requestTimeoutMillis = 5 * 60 * 1000L   // 5 minutes — covers 32 MB upload over 3G
                connectTimeoutMillis = 30_000L
                socketTimeoutMillis = 5 * 60 * 1000L     // match request timeout for large uploads
            }
            if (BuildConfig.DEBUG) {
                install(Logging) {
                    logger = object : Logger {
                        override fun log(message: String) {
                            Timber.tag("KtorHttp").d(message)
                        }
                    }
                    // HEADERS logs method/URL/status/headers without dumping request bodies —
                    // keeps multipart APK uploads out of logcat. Bump to LogLevel.BODY when
                    // you need to inspect JSON payloads (VT responses etc.).
                    level = LogLevel.HEADERS
                    sanitizeHeader { header ->
                        header.equals("Authorization", ignoreCase = true) ||
                            header.equals("x-apikey", ignoreCase = true) ||
                            header.equals("x-pro-token", ignoreCase = true)
                    }
                }
            }
        }
    }
    single {
        VirusDetecService(
            client = get(),
            deviceIdProvider = { DeviceIdProvider.getDeviceId(androidContext()) },
            proTokenProvider = { app.pwhs.core.network.ProTokenStore.getValidToken(androidContext()) },
        )
    }
    single { VirusTotalService(get()) }
    single { VirusDetecScanner(get<VirusDetecService>()) }
    single { VirusTotalScanner(get<VirusTotalService>()) }
    single { OfflineStaticScanner() }
    single { MockSecurityScanner() }
    single<SecurityPreferencesDataSource> { DefaultSecurityPreferencesDataSource() }
    single {
        SecurityScannerOrchestrator(
            scanners = mapOf(
                ScannerProviderId.VIRUSDETEC to get<VirusDetecScanner>(),
                ScannerProviderId.VIRUSTOTAL to get<VirusTotalScanner>(),
                ScannerProviderId.OFFLINE_STATIC to get<OfflineStaticScanner>(),
                ScannerProviderId.MOCK to get<MockSecurityScanner>(),
            ),
            preferencesDataSource = get(),
        )
    }
    single { VirusTotalNotifier(get()) }
    single { PackageDownloadService(get()) }
    single {
        ApkMirrorService(
            username = BuildConfig.APKMIRROR_API_USER,
            password = BuildConfig.APKMIRROR_API_PASS,
            appVersionName = BuildConfig.VERSION_NAME,
        )
    }
    single { ApkMirrorUploadNotifier(get()) }
    single {
        ApkMirrorUploadManager(
            service = get(),
            notifier = get(),
            appScope = get(qualifier = org.koin.core.qualifier.named("appScope")),
        )
    }
    single { InstallProgressNotifier(get(), get(), get()) }
    single { app.pwhs.universalinstaller.presentation.install.InstallPromptNotifier(get()) }
    single<app.pwhs.universalinstaller.domain.provider.PrivilegedProvider> {
        app.pwhs.universalinstaller.domain.provider.PrivilegedProviderImpl(get(), get())
    }

    single { app.pwhs.universalinstaller.domain.backup.BackupRestoreManager(get(), get(), get()) }

    viewModel {
        InstallViewModel(
            get(), get(), get(),
            get<SecurityScannerOrchestrator>(),
            get(), get(), get(), get(), get(), get(),
            get(qualifier = org.koin.core.qualifier.named("appScope")),
            get(),
        )
    }
    viewModelOf(::VirusTotalSettingViewModel)
    viewModelOf(::ManageViewModel)
    viewModelOf(::BackupsViewModel)
    viewModelOf(::AppInspectorViewModel)
    viewModelOf(::AppPermissionsViewModel)
    viewModelOf(::SettingViewModel)
    viewModelOf(::UninstallLogsViewModel)
    viewModelOf(::DownloadHistoryViewModel)
    viewModelOf(::SyncViewModel)
    viewModelOf(::BackupViewModel)
    viewModelOf(::SecurityViewModel)
    viewModelOf(::StatsViewModel)
}


