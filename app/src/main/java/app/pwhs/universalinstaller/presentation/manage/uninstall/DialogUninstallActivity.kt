package app.pwhs.universalinstaller.presentation.manage.uninstall

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.widget.Toast
import java.util.concurrent.atomic.AtomicBoolean
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.lifecycleScope
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.domain.AppThemePreset
import app.pwhs.core.domain.ThemeMode
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.local.UninstallLogDao
import app.pwhs.universalinstaller.domain.provider.PrivilegedExecutor
import app.pwhs.universalinstaller.domain.provider.PrivilegedProvider
import app.pwhs.universalinstaller.presentation.install.controller.InstallerBackendFactory
import app.pwhs.universalinstaller.presentation.install.controller.SystemAppMethod
import app.pwhs.universalinstaller.presentation.manage.util.ManageUninstallHelper
import app.pwhs.universalinstaller.presentation.manage.util.UninstallOptions
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import app.pwhs.universalinstaller.ui.theme.UniversalInstallerTheme
import app.pwhs.universalinstaller.util.LocaleHelper
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import ru.solrudev.ackpine.uninstaller.PackageUninstaller
import timber.log.Timber

/**
 * Dialog-style activity handling uninstall intents (ACTION_UNINSTALL_PACKAGE and ACTION_DELETE).
 * Provides a modern bottom sheet with options to preserve application data/cache,
 * uninstall for all users, and delete system apps.
 */
class DialogUninstallActivity : ComponentActivity() {

    private val packageUninstaller: PackageUninstaller by inject()
    private val uninstallLogDao: UninstallLogDao by inject()
    private val privilegedProvider: PrivilegedProvider by inject()
    private val backendFactory: InstallerBackendFactory by inject()

    private var targetPackageName: String? = null
    private val callbackDispatched = AtomicBoolean(false)

    companion object {
        private const val EXTRA_UNINSTALL_ALL_USERS_FALLBACK = "android.intent.extra.UNINSTALL_ALL_USERS"
        private const val EXTRA_CALLBACK = "android.content.pm.extra.CALLBACK"
        private const val DELETE_SUCCEEDED = 1
        private const val DELETE_FAILED_INTERNAL_ERROR = -1
        private const val DELETE_FAILED_ABORTED = -5
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val targetPackage = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra(Intent.EXTRA_PACKAGE_NAME)
            ?: intent.data?.pathSegments?.lastOrNull()

        if (targetPackage.isNullOrBlank()) {
            Timber.w("DialogUninstallActivity launched without target package name")
            finish()
            return
        }
        targetPackageName = targetPackage

        val pm = packageManager
        val appInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(targetPackage, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(targetPackage, 0)
            }
        }.getOrNull()

        if (appInfo == null) {
            Toast.makeText(this, getString(R.string.uninstall_no_apps_found), Toast.LENGTH_SHORT).show()
            finishWithOutcome(success = false, aborted = false, returnResult = true)
            return
        }

        val appName = pm.getApplicationLabel(appInfo).toString()
        val packageInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(targetPackage, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(targetPackage, 0)
            }
        }.getOrNull()
        val versionName = packageInfo?.versionName.orEmpty()
        val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val returnResult = intent.getBooleanExtra(Intent.EXTRA_RETURN_RESULT, false)
        val allUsersInitial = intent.getBooleanExtra(EXTRA_UNINSTALL_ALL_USERS_FALLBACK, false)

        setContent {
            val prefs by dataStore.data.collectAsState(initial = null)
            val themeModeName = prefs?.get(PreferencesKeys.THEME_MODE) ?: ThemeMode.System.name
            val themeMode = ThemeMode.entries.find { it.name == themeModeName } ?: ThemeMode.System
            val dynamicColor = prefs?.get(PreferencesKeys.DYNAMIC_COLOR) ?: false
            val amoledMode = prefs?.get(PreferencesKeys.AMOLED_MODE) ?: false
            val presetName = prefs?.get(PreferencesKeys.THEME_PRESET) ?: AppThemePreset.Orange.name
            val themePreset = AppThemePreset.entries.find { it.name == presetName } ?: AppThemePreset.Orange

            val defaultKeepData = prefs?.get(PreferencesKeys.SHIZUKU_UNINSTALL_KEEP_DATA) ?: false
            val defaultAllUsers = prefs?.get(PreferencesKeys.SHIZUKU_UNINSTALL_ALL_USERS) ?: allUsersInitial
            val defaultDeleteSystemApp = prefs?.get(PreferencesKeys.PRIVILEGED_UNINSTALL_DELETE_SYSTEM_APP) ?: isSystemApp
            val useShizukuPref = prefs?.get(PreferencesKeys.USE_SHIZUKU) ?: false
            val useRootPref = prefs?.get(PreferencesKeys.USE_ROOT) ?: false
            val useCustomPref = prefs?.get(PreferencesKeys.USE_CUSTOM_AUTHORIZER) ?: false

            val isPrivileged by produceState(initialValue = useShizukuPref || useRootPref || useCustomPref) {
                value = useShizukuPref || useRootPref || useCustomPref ||
                    (privilegedProvider.resolveExecutor(requestIfNeeded = false) != null)
            }

            val darkTheme = when (themeMode) {
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
                ThemeMode.System -> isSystemInDarkTheme()
            }

            UniversalInstallerTheme(
                darkTheme = darkTheme,
                dynamicColor = dynamicColor,
                amoledMode = amoledMode,
                themePreset = themePreset,
            ) {
                DialogUninstallSheet(
                    appName = appName,
                    packageName = targetPackage,
                    versionName = versionName,
                    isSystemApp = isSystemApp,
                    defaultKeepData = defaultKeepData,
                    defaultAllUsers = defaultAllUsers,
                    defaultDeleteSystemApp = defaultDeleteSystemApp,
                    isPrivileged = isPrivileged,
                    onCancel = {
                        finishWithOutcome(success = false, aborted = true, returnResult = returnResult)
                    },
                    onConfirmUninstall = { keepData, allUsers, deleteSystemApp ->
                        executeUninstall(
                            packageName = targetPackage,
                            appName = appName,
                            isSystemApp = isSystemApp,
                            deleteSystemApp = deleteSystemApp,
                            keepData = keepData,
                            allUsers = allUsers,
                            useShizuku = useShizukuPref,
                            useRoot = useRootPref,
                            useCustomAuthorizer = useCustomPref,
                            returnResult = returnResult,
                        )
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            targetPackageName?.let {
                dispatchDeleteCallback(it, DELETE_FAILED_ABORTED, "Aborted by user")
            }
        }
        super.onDestroy()
    }

    private fun dispatchDeleteCallback(packageName: String, returnCode: Int, message: String?) {
        if (!callbackDispatched.compareAndSet(false, true)) return
        val binder = intent?.extras?.getBinder(EXTRA_CALLBACK) ?: return
        runCatching {
            val stubClass = Class.forName("android.content.pm.IPackageDeleteObserver2\$Stub")
            val observer = stubClass.getMethod("asInterface", IBinder::class.java).invoke(null, binder) ?: return
            observer.javaClass.getMethod(
                "onPackageDeleted",
                String::class.java,
                Int::class.javaPrimitiveType,
                String::class.java,
            ).invoke(observer, packageName, returnCode, message)
        }.onFailure {
            Timber.w(it, "Failed to dispatch delete callback for %s", packageName)
        }
    }

    private fun finishWithOutcome(success: Boolean, aborted: Boolean = false, returnResult: Boolean = false) {
        if (returnResult) {
            setResult(if (success) RESULT_OK else RESULT_CANCELED)
        }
        targetPackageName?.let { pkg ->
            val code = when {
                success -> DELETE_SUCCEEDED
                aborted -> DELETE_FAILED_ABORTED
                else -> DELETE_FAILED_INTERNAL_ERROR
            }
            val msg = when {
                success -> null
                aborted -> "Aborted by user"
                else -> "Uninstall failed"
            }
            dispatchDeleteCallback(pkg, code, msg)
        }
        finish()
    }

    private fun executeUninstall(
        packageName: String,
        appName: String,
        isSystemApp: Boolean,
        deleteSystemApp: Boolean,
        keepData: Boolean,
        allUsers: Boolean,
        useShizuku: Boolean,
        useRoot: Boolean,
        useCustomAuthorizer: Boolean,
        returnResult: Boolean,
    ) {
        lifecycleScope.launch {
            val executor = privilegedProvider.resolveExecutor()
            val effectiveUseShizuku = useShizuku || executor == PrivilegedExecutor.Shizuku
            val effectiveUseRoot = useRoot || executor == PrivilegedExecutor.Root

            if (!effectiveUseShizuku && !effectiveUseRoot && !useCustomAuthorizer &&
                ManageUninstallHelper.isSelfDefaultUninstaller(this@DialogUninstallActivity)
            ) {
                val fallback = ManageUninstallHelper.findFallbackUninstallerComponent(this@DialogUninstallActivity)
                if (fallback != null) {
                    val forwardIntent = Intent(intent).apply {
                        component = fallback
                        flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
                        if (returnResult) addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
                    }
                    callbackDispatched.set(true)
                    runCatching {
                        startActivity(forwardIntent)
                        finish()
                        return@launch
                    }.onFailure {
                        callbackDispatched.set(false)
                        Timber.w(it, "Failed to forward uninstall to %s", fallback.flattenToShortString())
                    }
                }
                Toast.makeText(
                    this@DialogUninstallActivity,
                    getString(R.string.setting_default_uninstaller_needs_backend),
                    Toast.LENGTH_LONG,
                ).show()
                finishWithOutcome(success = false, aborted = false, returnResult = returnResult)
                return@launch
            }

            val success = if (isSystemApp && executor != null) {
                if (!deleteSystemApp) {
                    Toast.makeText(
                        this@DialogUninstallActivity,
                        getString(R.string.uninstall_notif_single_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                    finishWithOutcome(success = false, aborted = false, returnResult = returnResult)
                    return@launch
                }
                ManageUninstallHelper.performSystemUninstall(
                    packageName = packageName,
                    appName = appName,
                    method = SystemAppMethod.UninstallForUser0,
                    executor = executor,
                    backendFactory = backendFactory,
                    packageUninstaller = packageUninstaller,
                    uninstallLogDao = uninstallLogDao,
                )
            } else {
                val opts = UninstallOptions(
                    useShizuku = effectiveUseShizuku,
                    useRoot = effectiveUseRoot,
                    useCustomAuthorizer = useCustomAuthorizer,
                    keepData = keepData,
                    allUsers = allUsers,
                )
                ManageUninstallHelper.performUninstall(
                    context = this@DialogUninstallActivity,
                    packageName = packageName,
                    appName = appName,
                    opts = opts,
                    packageUninstaller = packageUninstaller,
                    uninstallLogDao = uninstallLogDao,
                    backendFactory = backendFactory,
                )
            }

            if (success) {
                Toast.makeText(
                    this@DialogUninstallActivity,
                    getString(R.string.uninstall_notif_single_success),
                    Toast.LENGTH_SHORT,
                ).show()
                finishWithOutcome(success = true, returnResult = returnResult)
            } else {
                Toast.makeText(
                    this@DialogUninstallActivity,
                    getString(R.string.uninstall_notif_single_failed),
                    Toast.LENGTH_SHORT,
                ).show()
                finishWithOutcome(success = false, returnResult = returnResult)
            }
        }
    }
}
