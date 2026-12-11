package app.pwhs.universalinstaller.data.remote.apkmirror

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.koin.core.context.GlobalContext

/**
 * Handles notification actions (e.g. Cancel) for background APKMirror uploads.
 */
class ApkMirrorUploadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CANCEL_UPLOAD) return
        val targetKey = intent.getStringExtra(EXTRA_TARGET_KEY) ?: return
        GlobalContext.getOrNull()
            ?.getOrNull<ApkMirrorUploadManager>()
            ?.cancelUpload(targetKey)
    }

    companion object {
        const val ACTION_CANCEL_UPLOAD = "app.pwhs.universalinstaller.action.CANCEL_APKMIRROR_UPLOAD"
        const val EXTRA_TARGET_KEY = "extra_apkmirror_target_key"
    }
}
