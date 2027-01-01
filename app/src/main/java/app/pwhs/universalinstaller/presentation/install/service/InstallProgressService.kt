package app.pwhs.universalinstaller.presentation.install.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.pwhs.universalinstaller.presentation.install.InstallProgressNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import timber.log.Timber

/**
 * Foreground service that keeps the application process alive while one or more
 * package installations are in progress.
 *
 * Prevents aggressive OEM task killers (such as RedMagic OS, MIUI/HyperOS, etc.)
 * and standard Android task cleanup from terminating active installation sessions
 * when the user swipes the app away in the Recent Apps screen.
 */
class InstallProgressService : Service() {

    private val installNotifier: InstallProgressNotifier by inject()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var safetyTimeoutJob: Job? = null
    private var startedAtMs: Long = 0L
    @Volatile
    private var isInForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        synchronized(stateLock) {
            activeInstance = this
            startPending = false
        }
        // Satisfy the startForegroundService() contract as early as possible so a quick
        // stop/cancel before onStartCommand() cannot trigger ForegroundServiceDidNotStartInTimeException.
        val initial = installNotifier.buildProgressNotification()
            ?: installNotifier.buildFallbackStoppingNotification()
        startForegroundWithNotification(initial)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val shouldStop = intent?.action == ACTION_STOP || synchronized(stateLock) { stopRequested }
        if (shouldStop) {
            Timber.i("InstallProgressService: stopping (action=%s, startId=%d)", intent?.action, startId)
            if (!isInForeground) {
                startForegroundWithNotification(installNotifier.buildFallbackStoppingNotification())
            }
            stopForegroundService()
            return START_NOT_STICKY
        }

        val notification = installNotifier.buildProgressNotification()
        if (notification != null) {
            if (startedAtMs == 0L) {
                startedAtMs = android.os.SystemClock.elapsedRealtime()
            }
            Timber.i("InstallProgressService: starting/updating foreground (startId=%d)", startId)
            startForegroundWithNotification(notification)
            scheduleSafetyTimeout()
        } else {
            Timber.i("InstallProgressService: no active installs (startId=%d), stopping cleanly", startId)
            if (!isInForeground) {
                startForegroundWithNotification(installNotifier.buildFallbackStoppingNotification())
            }
            stopForegroundService()
        }

        return START_NOT_STICKY
    }

    internal fun refreshFromNotifier() {
        if (synchronized(stateLock) { stopRequested }) {
            stopForegroundService()
            return
        }
        val notification = installNotifier.buildProgressNotification()
        if (notification != null) {
            if (startedAtMs == 0L) {
                startedAtMs = android.os.SystemClock.elapsedRealtime()
            }
            startForegroundWithNotification(notification)
            scheduleSafetyTimeout()
        } else {
            stopForegroundService()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val elapsedMs = if (startedAtMs > 0L) android.os.SystemClock.elapsedRealtime() - startedAtMs else 0L
        Timber.w(
            "InstallProgressService: system FGS timeout reached (startId=%d, fgsType=%d, elapsedMs=%d), stopping immediately",
            startId,
            fgsType,
            elapsedMs,
        )
        installNotifier.onServiceTimeout()
        stopForegroundService()
    }

    private fun scheduleSafetyTimeout() {
        safetyTimeoutJob?.cancel()
        safetyTimeoutJob = serviceScope.launch {
            delay(MAX_RUN_DURATION_MS)
            val elapsedMs = if (startedAtMs > 0L) android.os.SystemClock.elapsedRealtime() - startedAtMs else 0L
            Timber.w(
                "InstallProgressService: safety timeout reached after %d ms, forcing stop",
                elapsedMs,
            )
            installNotifier.onServiceTimeout()
            stopForegroundService()
        }
    }

    private fun startForegroundWithNotification(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(
                this,
                InstallProgressNotifier.NOTIF_ID_PROGRESS,
                notification,
                fgsType,
            )
            isInForeground = true
        } catch (e: Exception) {
            isInForeground = false
            Timber.e(e, "Failed to start InstallProgressService in foreground")
            stopSelf()
        }
    }

    private fun stopForegroundService() {
        safetyTimeoutJob?.cancel()
        safetyTimeoutJob = null
        val elapsedMs = if (startedAtMs > 0L) android.os.SystemClock.elapsedRealtime() - startedAtMs else 0L
        startedAtMs = 0L
        isInForeground = false
        Timber.i("InstallProgressService: stopping foreground service (elapsedMs=%d)", elapsedMs)
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            Timber.w(e, "Failed to stop foreground for InstallProgressService")
        }
        stopSelf()
    }

    override fun onDestroy() {
        synchronized(stateLock) {
            if (activeInstance === this) {
                activeInstance = null
            }
        }
        isInForeground = false
        safetyTimeoutJob?.cancel()
        safetyTimeoutJob = null
        serviceScope.cancel()
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            Timber.w(e, "Failed to remove foreground in onDestroy for InstallProgressService")
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Timber.i("InstallProgressService: Task removed from Recents, keeping service alive for ongoing install(s)")
    }

    companion object {
        const val ACTION_START = "app.pwhs.universalinstaller.action.START_INSTALL_SERVICE"
        const val ACTION_STOP = "app.pwhs.universalinstaller.action.STOP_INSTALL_SERVICE"

        /** Fail-safe ceiling well below Android 15+'s 6-hour dataSync FGS timeout. */
        private const val MAX_RUN_DURATION_MS = 30L * 60L * 1000L

        private val stateLock = Any()
        private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

        @Volatile
        private var activeInstance: InstallProgressService? = null

        @Volatile
        private var startPending = false

        @Volatile
        private var stopRequested = false

        fun start(context: Context) {
            val existing = synchronized(stateLock) {
                stopRequested = false
                val instance = activeInstance
                if (instance != null && instance.isInForeground) {
                    instance
                } else {
                    startPending = true
                    null
                }
            }
            if (existing != null) {
                mainHandler.post { existing.refreshFromNotifier() }
                return
            }

            val intent = Intent(context, InstallProgressService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                synchronized(stateLock) { startPending = false }
                Timber.e(e, "Cannot start InstallProgressService as foreground service")
            }
        }

        fun stop(context: Context) {
            val running = synchronized(stateLock) {
                stopRequested = true
                val instance = activeInstance
                if (instance != null && instance.isInForeground) {
                    instance
                } else {
                    // Do not call context.stopService() while a startForegroundService() promise
                    // is still pending — let onCreate()/onStartCommand() promote and stop cleanly.
                    null
                }
            }
            if (running != null) {
                mainHandler.post {
                    val stillShouldStop = synchronized(stateLock) {
                        stopRequested && activeInstance === running
                    }
                    if (stillShouldStop) {
                        running.stopForegroundService()
                    }
                }
            }
        }
    }
}
