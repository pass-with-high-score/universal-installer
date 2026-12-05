package app.pwhs.universalinstaller.presentation.install.util

import android.app.Application
import app.pwhs.universalinstaller.data.local.InstallHistoryDao
import app.pwhs.universalinstaller.domain.repository.SessionDataRepository
import app.pwhs.universalinstaller.presentation.install.controller.BaseInstallController
import app.pwhs.universalinstaller.presentation.install.controller.CustomInstallController
import app.pwhs.universalinstaller.presentation.install.controller.DefaultInstallController
import app.pwhs.universalinstaller.presentation.install.controller.DhizukuInstallController
import app.pwhs.universalinstaller.presentation.install.controller.InstallerBackendFactory
import app.pwhs.universalinstaller.presentation.install.controller.ManualInstallController
import app.pwhs.universalinstaller.presentation.install.controller.MicroGInstallController
import app.pwhs.universalinstaller.presentation.install.controller.ShizukuInstallController
import app.pwhs.universalinstaller.util.DhizukuCompat
import ru.solrudev.ackpine.installer.PackageInstaller
import ru.solrudev.ackpine.uninstaller.PackageUninstaller

internal class InstallControllerHolder(
    private val application: Application,
    packageInstaller: PackageInstaller,
    sessionDataRepository: SessionDataRepository,
    historyDao: InstallHistoryDao,
    val backendFactory: InstallerBackendFactory,
    private val packageUninstaller: PackageUninstaller,
) {
    val defaultController = DefaultInstallController(
        application, packageInstaller, sessionDataRepository, historyDao,
    )
    val shizukuController = ShizukuInstallController(
        application, packageInstaller, sessionDataRepository, historyDao,
    )
    val manualController = ManualInstallController(
        application, packageInstaller, sessionDataRepository, historyDao, backendFactory,
    )
    val dhizukuController: BaseInstallController? by lazy {
        if (!DhizukuCompat.isSupported) null
        else DhizukuInstallController(application, packageInstaller, sessionDataRepository, historyDao)
    }
    val rootController: BaseInstallController? = backendFactory.createRootController(
        application, packageInstaller, sessionDataRepository, historyDao,
    )
    val customController = CustomInstallController(
        application, packageInstaller, sessionDataRepository, historyDao,
    )
    val microGController = MicroGInstallController(
        application, packageInstaller, sessionDataRepository, historyDao,
    )

    suspend fun activeController(profileId: String? = null): BaseInstallController =
        InstallSessionManager.activeController(
            context = application,
            profileId = profileId,
            defaultController = defaultController,
            shizukuController = shizukuController,
            rootController = rootController,
            dhizukuController = dhizukuController,
            customController = customController,
            microGController = microGController,
            backendFactory = backendFactory,
        )

    suspend fun uninstallConflictingApp(packageName: String, profileId: String?): Boolean =
        InstallSessionManager.uninstallConflictingApp(
            context = application,
            packageName = packageName,
            profileId = profileId,
            defaultController = defaultController,
            shizukuController = shizukuController,
            rootController = rootController,
            dhizukuController = dhizukuController,
            customController = customController,
            microGController = microGController,
            backendFactory = backendFactory,
            packageUninstaller = packageUninstaller,
        )
}
