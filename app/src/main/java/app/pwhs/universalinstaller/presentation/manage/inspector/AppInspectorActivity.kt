package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Context
import android.content.Intent
import android.os.Bundle
import app.pwhs.universalinstaller.base.BaseActivity

class AppInspectorActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val packageName = intent?.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val initialTab = intent?.getIntExtra(EXTRA_INITIAL_TAB, InspectorTab.Overview.index)
            ?: InspectorTab.Overview.index
        if (packageName.isBlank()) {
            finish()
            return
        }
        setContentWithTheme {
            AppInspectorScreen(
                packageName = packageName,
                initialTab = initialTab,
                onBack = { finish() },
            )
        }
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"

        fun createIntent(
            context: Context,
            packageName: String,
            initialTab: InspectorTab = InspectorTab.Overview,
        ): Intent = Intent(context, AppInspectorActivity::class.java).apply {
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_INITIAL_TAB, initialTab.index)
        }
    }
}
