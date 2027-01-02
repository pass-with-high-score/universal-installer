package app.pwhs.universalinstaller.presentation.install.controller

import android.content.Context
import android.content.Intent
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.data.local.InstallHistoryDao
import app.pwhs.universalinstaller.data.local.InstallHistoryEntity
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.domain.model.SessionData
import app.pwhs.universalinstaller.presentation.install.InstallErrorHelper
import app.pwhs.universalinstaller.presentation.install.util.AbiCompatibilityHelper
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import app.pwhs.universalinstaller.review.ReviewGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import ru.solrudev.ackpine.resources.ResolvableString
import timber.log.Timber
import java.util.Locale

internal object InstallHistoryRecorder {

    suspend fun handleCreateSessionFailure(
        context: Context,
        historyDao: InstallHistoryDao,
        sessionData: SessionData,
        uris: List<android.net.Uri>,
        originalUri: android.net.Uri?,
        deleteAfterInstall: Boolean,
        allowDowngrade: Boolean,
        e: Exception,
        telemetryMethod: String,
        reportFailure: (ClassifiedException) -> Unit,
    ): SessionData {
        Timber.e(e, "Failed to create install session (%s)", telemetryMethod)
        val classified = classifyException(e)
        reportFailure(classified)
        val info = InstallErrorHelper.resolveException(context, e.message)
        val userMessage = "${info.title}\n${info.guidance}"
        val failedData = sessionData.copy(
            uris = uris,
            originalUri = originalUri,
            deleteAfterInstall = deleteAfterInstall,
            allowDowngrade = allowDowngrade,
            error = ResolvableString.raw(userMessage),
        )
        saveHistory(context, historyDao, failedData, success = false, errorMessage = userMessage)
        return failedData
    }

    private fun isSplitFileName(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        return lower.endsWith(".xapk") ||
            lower.endsWith(".apks") ||
            lower.endsWith(".apkm") ||
            lower.endsWith(".zip")
    }

    data class ClassifiedException(
        val errorCode: String,
        val errorType: String,
        val errorReason: String,
    )

    fun classifyException(e: Exception): ClassifiedException {
        val isFrp = InstallErrorHelper.isFrpException(e)
        val isAbi = AbiCompatibilityHelper.isAbiErrorMessage(e.message)
        val isSecurity = e is SecurityException || InstallErrorHelper.isSecurityMessage(e.message)
        val isNoCertificates = InstallErrorHelper.isNoCertificatesMessage(e.message)
        val isMissingSplit = InstallErrorHelper.isMissingSplitMessage(e.message)
        val isStorage = InstallErrorHelper.isInsufficientStorageMessage(e.message) ||
            InstallErrorHelper.isInsufficientStorageMessage(e.cause?.message)
        val isTestOnly = InstallErrorHelper.isTestOnlyMessage(e.message) ||
            InstallErrorHelper.isTestOnlyMessage(e.cause?.message)
        val isUserRestricted = InstallErrorHelper.isUserRestrictedMessage(e.message) ||
            InstallErrorHelper.isUserRestrictedMessage(e.cause?.message)
        val errorCode = when {
            isFrp -> "INSTALL_FAILED_SECURITY_FRP"
            isAbi -> "INSTALL_FAILED_CPU_ABI_INCOMPATIBLE"
            isNoCertificates -> "INSTALL_PARSE_FAILED_NO_CERTIFICATES"
            isMissingSplit -> "INSTALL_FAILED_MISSING_SPLIT"
            isStorage -> "INSTALL_FAILED_INSUFFICIENT_STORAGE"
            isTestOnly -> "INSTALL_FAILED_TEST_ONLY"
            isUserRestricted -> "INSTALL_FAILED_USER_RESTRICTED"
            isSecurity -> "INSTALL_FAILED_SECURITY_EXCEPTION"
            else -> "INSTALL_FAILED_INTERNAL_ERROR"
        }
        val errorType = when {
            isFrp -> "security_frp"
            isAbi -> "incompatible_device"
            isNoCertificates -> "corrupted_package"
            isMissingSplit -> "missing_split"
            isStorage -> "insufficient_storage"
            isTestOnly -> "test_only"
            isUserRestricted -> "permission_denied"
            isSecurity -> "permission_denied"
            else -> "internal_error"
        }
        val errorReason = when {
            isFrp -> "security_frp"
            isAbi -> "abi_incompatible"
            isNoCertificates -> "no_certificates"
            isMissingSplit -> "missing_split"
            isStorage -> "insufficient_storage"
            isTestOnly -> "test_only"
            isUserRestricted -> "user_restricted"
            isSecurity -> "SecurityException"
            else -> e.javaClass.simpleName
        }
        return ClassifiedException(errorCode, errorType, errorReason)
    }

    suspend fun saveHistory(
        context: Context,
        historyDao: InstallHistoryDao,
        sessionData: SessionData?,
        success: Boolean,
        errorMessage: String? = null,
        onUniqueSessionRecorded: ((SessionData, Boolean) -> Unit)? = null,
    ) {
        if (sessionData == null) return
        try {
            val rowId = historyDao.insert(
                InstallHistoryEntity(
                    appName = sessionData.appName.ifEmpty { sessionData.name },
                    packageName = sessionData.packageName,
                    fileName = sessionData.name,
                    versionName = sessionData.versionName,
                    oldVersionName = sessionData.oldVersionName,
                    fileSizeBytes = sessionData.fileSizeBytes,
                    iconPath = sessionData.iconPath,
                    success = success,
                    errorMessage = errorMessage,
                    sessionId = sessionData.id.toString(),
                    installerMode = sessionData.installerMode,
                    operationType = sessionData.operationType,
                    filePath = sessionData.filePath,
                )
            )
            if (rowId != -1L) {
                val isSplitBundle = sessionData.uris.size > 1 ||
                    isSplitFileName(sessionData.name)
                if (success) ReviewGate.recordSuccessfulInstall(context, isComplexInstall = isSplitBundle)
                if (sessionData.sha256.isNotBlank() && sessionData.packageName.isNotBlank()) {
                    TrustDoctorServiceProvider.reportInstallOutcomeAsync(
                        context = context,
                        sha256 = sessionData.sha256,
                        packageName = sessionData.packageName,
                        success = success,
                    )
                }
                onUniqueSessionRecorded?.invoke(sessionData, success)
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to save install history")
        }
    }

    suspend fun autoOpenAppIfNeeded(defaultContext: Context, packageName: String?, context: Context?) {
        if (packageName.isNullOrBlank()) return
        val targetContext = context ?: defaultContext
        val prefs = runCatching { targetContext.dataStore.data.first() }.getOrNull()
        val autoOpen = prefs?.get(PreferencesKeys.AUTO_OPEN_AFTER_INSTALL) ?: false
        if (!autoOpen) return
        withContext(Dispatchers.Main) {
            val intent = targetContext.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { targetContext.startActivity(intent) }
                    .onFailure { Timber.e(it, "Failed to auto-open app $packageName") }
            }
        }
    }
}
