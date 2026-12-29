package app.pwhs.updater.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.updater.data.repo.AppUpdateRepository
import app.pwhs.updater.presentation.UpdatesActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Background worker that periodically checks for new releases across all tracked apps.
 */
class PeriodicUpdateCheckWorker(
    private val context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params), KoinComponent {

    private val repository: AppUpdateRepository by inject()

    override suspend fun doWork(): Result {
        return try {
            val prefs = context.dataStore.data.first()
            val githubToken = prefs[SharedPrefsKeys.GITHUB_PAT_TOKEN].orEmpty()
            val gitlabToken = prefs[SharedPrefsKeys.GITLAB_PAT_TOKEN].orEmpty()
            val codebergToken = prefs[SharedPrefsKeys.CODEBERG_PAT_TOKEN].orEmpty()
            val notificationsEnabled = prefs[SharedPrefsKeys.UPDATE_CHECK_NOTIFICATIONS_ENABLED] ?: true

            val trackedApps = repository.getAllTrackedApps().firstOrNull().orEmpty()
            val appsWithUpdates = mutableListOf<String>()

            for (app in trackedApps) {
                val lowerUrl = app.sourceUrl.lowercase()
                val token = when {
                    lowerUrl.contains("github.com") -> githubToken.takeIf { it.isNotBlank() }
                    lowerUrl.contains("gitlab.com") -> gitlabToken.takeIf { it.isNotBlank() }
                    lowerUrl.contains("codeberg.org") -> codebergToken.takeIf { it.isNotBlank() }
                    else -> null
                }
                val result = repository.checkForUpdate(app.packageName, token)
                val checked = result.getOrNull() ?: app
                if (checked.hasUpdate) {
                    appsWithUpdates.add(checked.appName)
                }
            }

            context.dataStore.edit { editable ->
                editable[SharedPrefsKeys.UPDATE_CHECK_LAST_SUCCESS_AT] = System.currentTimeMillis()
            }

            if (notificationsEnabled && appsWithUpdates.isNotEmpty() && canPostNotifications()) {
                sendUpdateNotification(appsWithUpdates)
            }

            Result.success()
        } catch (e: Exception) {
            Timber.e(e, "PeriodicUpdateCheckWorker failed")
            Result.retry()
        }
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun sendUpdateNotification(appNames: List<String>) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channelId = "app_updates_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "App Updates",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Notifications for tracked app updates"
            }
            notificationManager.createNotificationChannel(channel)
        }

        val pendingIntent = createUpdatesPendingIntent(requestCode = 1001)

        val title = if (appNames.size == 1) {
            "Update available for ${appNames.first()}"
        } else {
            "${appNames.size} app updates available"
        }

        val content = if (appNames.size == 1) {
            "Tap to download and install the latest release."
        } else {
            appNames.take(3).joinToString(", ") + if (appNames.size > 3) " and more..." else ""
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(content)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        notificationManager.notify(1001, notification)
    }

    private fun createUpdatesPendingIntent(requestCode: Int): PendingIntent {
        val intent = Intent(context, UpdatesActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val WORK_NAME = "PeriodicUpdateCheckWork"
        const val DEFAULT_INTERVAL_HOURS = 12L

        fun parseIntervalHours(raw: String?): Long = raw?.toLongOrNull() ?: DEFAULT_INTERVAL_HOURS

        suspend fun syncScheduleFromPreferences(
            context: Context,
            replaceExisting: Boolean = false,
        ) {
            val prefs = context.dataStore.data.first()
            val intervalHours = parseIntervalHours(prefs[SharedPrefsKeys.UPDATE_CHECK_INTERVAL_HOURS])
            val wifiOnly = prefs[SharedPrefsKeys.UPDATE_CHECK_WIFI_ONLY] ?: false
            schedule(
                context = context,
                intervalHours = intervalHours,
                requiresWifi = wifiOnly,
                replaceExisting = replaceExisting,
            )
        }

        fun schedule(
            context: Context,
            intervalHours: Long = DEFAULT_INTERVAL_HOURS,
            requiresWifi: Boolean = false,
            requiresCharging: Boolean = false,
            replaceExisting: Boolean = false,
        ) {
            if (intervalHours <= 0L) {
                cancel(context)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (requiresWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresCharging(requiresCharging)
                .build()

            val request = PeriodicWorkRequestBuilder<PeriodicUpdateCheckWorker>(
                repeatInterval = intervalHours.coerceAtLeast(6),
                repeatIntervalTimeUnit = TimeUnit.HOURS,
            )
                .setConstraints(constraints)
                .build()

            val policy = if (replaceExisting) {
                ExistingPeriodicWorkPolicy.UPDATE
            } else {
                ExistingPeriodicWorkPolicy.KEEP
            }

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                policy,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
