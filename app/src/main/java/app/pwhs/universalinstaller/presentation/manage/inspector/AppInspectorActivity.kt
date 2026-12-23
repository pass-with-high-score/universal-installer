package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import app.pwhs.core.telemetry.TelemetryEvents
import app.pwhs.universalinstaller.base.BaseActivity

class AppInspectorActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val packageName = intent?.getStringExtra(EXTRA_PACKAGE_NAME)?.takeIf { it.isNotBlank() }
        val apkUri = intent?.getStringExtra(EXTRA_APK_URI)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val initialTab = intent?.getIntExtra(EXTRA_INITIAL_TAB, InspectorTab.Overview.index)
            ?: InspectorTab.Overview.index
        val source = intent?.getStringExtra(EXTRA_SOURCE)?.takeIf { it.isNotBlank() }
            ?: if (apkUri != null) TelemetryEvents.INSPECTOR_SOURCE_MANAGE_FILE
            else TelemetryEvents.INSPECTOR_SOURCE_MANAGE_APP
        if (packageName == null && apkUri == null) {
            finish()
            return
        }
        setContentWithTheme {
            AppInspectorScreen(
                packageName = packageName,
                apkUri = apkUri,
                initialTab = initialTab,
                source = source,
                onBack = { finish() },
            )
        }
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APK_URI = "extra_apk_uri"
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        const val EXTRA_SOURCE = "extra_source"

        fun createIntent(
            context: Context,
            packageName: String,
            initialTab: InspectorTab = InspectorTab.Overview,
            source: String = TelemetryEvents.INSPECTOR_SOURCE_MANAGE_APP,
        ): Intent = Intent(context, AppInspectorActivity::class.java).apply {
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_INITIAL_TAB, initialTab.index)
            putExtra(EXTRA_SOURCE, source)
        }

        fun createFileIntent(
            context: Context,
            uri: Uri,
            initialTab: InspectorTab = InspectorTab.Overview,
            source: String = TelemetryEvents.INSPECTOR_SOURCE_MANAGE_FILE,
        ): Intent = Intent(context, AppInspectorActivity::class.java).apply {
            putExtra(EXTRA_APK_URI, uri.toString())
            putExtra(EXTRA_INITIAL_TAB, initialTab.index)
            putExtra(EXTRA_SOURCE, source)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
