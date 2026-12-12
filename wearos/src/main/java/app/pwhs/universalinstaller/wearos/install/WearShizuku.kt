package app.pwhs.universalinstaller.wearos.install

import android.content.Context
import android.content.pm.PackageManager
import app.pwhs.core.util.ShizukuStarterHelper
import rikka.shizuku.Shizuku

/** Shizuku readiness & permission helper for Wear OS. */
object WearShizuku {
    const val PERMISSION_REQUEST = 71

    enum class Status { Missing, Stopped, Unsupported, PermissionRequired, Ready }

    fun hasPermission(context: Context): Boolean = try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(ShizukuStarterHelper.SHEVERY_PERMISSION) == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun status(context: Context): Status = try {
        when {
            !Shizuku.pingBinder() -> {
                val installed = ShizukuStarterHelper.isManagerInstalled(context)
                if (installed) Status.Stopped else Status.Missing
            }
            Shizuku.isPreV11() -> Status.Unsupported
            !hasPermission(context) -> Status.PermissionRequired
            else -> Status.Ready
        }
    } catch (_: Throwable) {
        Status.Stopped
    }

    fun requestPermission(): Boolean = try {
        Shizuku.requestPermission(PERMISSION_REQUEST)
        true
    } catch (_: Throwable) {
        false
    }
}
