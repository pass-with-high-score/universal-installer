package app.pwhs.universalinstaller.data.remote.apkmirror

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.Formatter
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.install.InstallActivity
import app.pwhs.universalinstaller.presentation.manage.ManageActivity
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Status-bar progress and result notifications for user-initiated APKMirror uploads
 * that continue running after the user backgrounds or dismisses the submit sheet.
 */
class ApkMirrorUploadNotifier(private val context: Context) {

    private val nm: NotificationManager? = context.getSystemService()
    private val lastProgressMs = ConcurrentHashMap<Int, Long>()
    private val resultIdCounter = AtomicInteger(NOTIF_ID_RESULT_BASE)

    init {
        ensureChannels()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = nm ?: return
        if (manager.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PROGRESS,
                    context.getString(R.string.apkmirror_notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.apkmirror_notif_channel_desc)
                    setShowBadge(false)
                },
            )
        }
        if (manager.getNotificationChannel(CHANNEL_RESULT) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_RESULT,
                    context.getString(R.string.apkmirror_notif_result_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.apkmirror_notif_channel_desc)
                },
            )
        }
    }

    fun allocateProgressId(): Int = NOTIF_ID_PROGRESS_BASE + (resultIdCounter.incrementAndGet() % 500)

    fun notifyProgress(
        notificationId: Int,
        targetKey: String,
        target: ApkMirrorTarget,
        bytesSent: Long,
        totalBytes: Long,
    ) {
        val manager = nm ?: return
        val appName = target.appName
        val now = SystemClock.elapsedRealtime()
        val prev = lastProgressMs[notificationId] ?: 0L
        val isEdge = bytesSent == 0L || (totalBytes in 1..bytesSent)
        if (!isEdge && now >= prev && now - prev < 250L) return
        lastProgressMs[notificationId] = now

        val isProcessing = totalBytes > 0L && bytesSent >= totalBytes
        val indeterminate = totalBytes <= 0L || isProcessing
        val percent = if (totalBytes > 0L) {
            ((bytesSent * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else {
            0
        }

        val title = if (isProcessing) {
            context.getString(R.string.apkmirror_notif_processing_title, appName)
        } else {
            context.getString(R.string.apkmirror_notif_uploading_title, appName)
        }
        val text = when {
            isProcessing -> context.getString(R.string.apkmirror_processing_desc)
            totalBytes > 0L -> "${Formatter.formatShortFileSize(context, bytesSent)} / ${Formatter.formatShortFileSize(context, totalBytes)} ($percent%)"
            else -> context.getString(R.string.apkmirror_uploading_title)
        }

        val cancelIntent = Intent(context, ApkMirrorUploadActionReceiver::class.java).apply {
            action = ApkMirrorUploadActionReceiver.ACTION_CANCEL_UPLOAD
            putExtra(ApkMirrorUploadActionReceiver.EXTRA_TARGET_KEY, targetKey)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, percent, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.cancel),
                cancelPendingIntent,
            )
            .setContentIntent(createOpenSheetPendingIntent(notificationId, targetKey, target))

        runCatching { manager.notify(notificationId, builder.build()) }
    }

    fun notifySuccess(
        progressNotificationId: Int,
        targetKey: String,
        target: ApkMirrorTarget,
        message: String,
        likelyReceivedOnTimeout: Boolean = false,
    ) {
        val manager = nm ?: return
        val appName = target.appName
        lastProgressMs.remove(progressNotificationId)
        runCatching { manager.cancel(progressNotificationId) }

        val trimmed = message.trim()
        val body = when {
            likelyReceivedOnTimeout -> context.getString(app.pwhs.core.R.string.apkmirror_upload_timeout_likely_received)
            trimmed.isBlank() || trimmed.equals("UPLOADOK", ignoreCase = true) || trimmed.startsWith("{") ->
                context.getString(R.string.apkmirror_upload_success_desc)
            else -> trimmed
        }
        val resultId = resultIdCounter.incrementAndGet()
        val builder = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(context.getString(R.string.apkmirror_notif_success_title, appName))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(createOpenSheetPendingIntent(resultId, targetKey, target))

        runCatching { manager.notify(resultId, builder.build()) }
        Handler(Looper.getMainLooper()).post {
            runCatching {
                Toast.makeText(
                    context,
                    context.getString(R.string.apkmirror_upload_success_toast, appName),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun notifyError(
        progressNotificationId: Int,
        targetKey: String,
        target: ApkMirrorTarget,
        errorMessage: String,
        link: String? = null,
    ) {
        val manager = nm ?: return
        val appName = target.appName
        lastProgressMs.remove(progressNotificationId)
        runCatching { manager.cancel(progressNotificationId) }

        val resultId = resultIdCounter.incrementAndGet()
        val builder = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.apkmirror_notif_error_title, appName))
            .setContentText(errorMessage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(errorMessage))
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        val tapIntent = if (!link.isNullOrBlank()) {
            createOpenUrlPendingIntent(resultId, link)
        } else {
            createOpenSheetPendingIntent(resultId, targetKey, target)
        }
        builder.setContentIntent(tapIntent)

        runCatching { manager.notify(resultId, builder.build()) }
    }

    private fun createOpenSheetPendingIntent(
        requestCode: Int,
        targetKey: String,
        target: ApkMirrorTarget,
    ): PendingIntent {
        val hostClass = when (target) {
            is ApkMirrorTarget.InstalledAppTarget -> ManageActivity::class.java
            is ApkMirrorTarget.UriTarget -> InstallActivity::class.java
        }
        val intent = Intent(context, hostClass).apply {
            action = ACTION_OPEN_UPLOAD_SHEET
            putExtra(EXTRA_OPEN_TARGET_KEY, targetKey)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createOpenUrlPendingIntent(requestCode: Int, url: String): PendingIntent {
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            viewIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun cancelProgress(progressNotificationId: Int) {
        lastProgressMs.remove(progressNotificationId)
        runCatching { nm?.cancel(progressNotificationId) }
    }

    companion object {
        const val ACTION_OPEN_UPLOAD_SHEET = "app.pwhs.universalinstaller.action.OPEN_APKMIRROR_UPLOAD"
        const val EXTRA_OPEN_TARGET_KEY = "extra_open_apkmirror_target_key"
        private const val CHANNEL_PROGRESS = "apkmirror_upload_progress"
        private const val CHANNEL_RESULT = "apkmirror_upload_result"
        private const val NOTIF_ID_PROGRESS_BASE = 4600
        private const val NOTIF_ID_RESULT_BASE = 5200
    }
}
