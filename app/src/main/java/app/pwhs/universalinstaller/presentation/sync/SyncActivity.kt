package app.pwhs.universalinstaller.presentation.sync

import android.net.Uri
import android.os.Build
import android.os.Bundle
import app.pwhs.universalinstaller.base.BaseActivity
import org.koin.androidx.viewmodel.ext.android.viewModel

class SyncActivity : BaseActivity() {

    private val viewModel: SyncViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialTab = intent?.getIntExtra(EXTRA_INITIAL_TAB, TAB_SEND) ?: TAB_SEND
        val initialQuickDropUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_PENDING_PACKAGE_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_PENDING_PACKAGE_URI)
        }
        setContentWithTheme {
            SyncScreen(
                viewModel = viewModel,
                initialTab = initialTab,
                initialQuickDropUri = initialQuickDropUri,
            )
        }
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        const val EXTRA_PENDING_PACKAGE_URI = "extra_pending_package_uri"
        const val TAB_SEND = 0
        const val TAB_RECEIVE = 1
        const val TAB_QUICK_DROP = 2
    }
}
