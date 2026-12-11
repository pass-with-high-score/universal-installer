package app.pwhs.universalinstaller.presentation.sync

import android.net.Uri
import android.os.Build
import android.os.Bundle
import app.pwhs.universalinstaller.base.BaseActivity

/**
 * Mobile client screen for sending APKs to Android TV.
 * Supports optional [EXTRA_PENDING_PACKAGE_URI] to queue an extracted APK for automatic upload.
 */
class SendToTvActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_PENDING_PACKAGE_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_PENDING_PACKAGE_URI)
        }
        setContentWithTheme {
            SendToTvScreen(
                initialPackageUri = initialUri,
                onBack = { finish() },
            )
        }
    }

    companion object {
        const val EXTRA_PENDING_PACKAGE_URI = "extra_pending_package_uri"
    }
}
