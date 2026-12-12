package app.pwhs.universalinstaller.presentation.setting.backup

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.pwhs.core.billing.BillingManager
import app.pwhs.universalinstaller.base.BaseActivity
import app.pwhs.universalinstaller.presentation.pro.UpgradeProBottomSheet
import org.koin.compose.koinInject

class CloudSyncActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentWithTheme {
            val billingManager: BillingManager = koinInject()
            var showProSheet by remember { mutableStateOf(false) }

            CloudSyncScreen(
                onBack = { finish() },
                onUpgradePro = { showProSheet = true },
                billingManager = billingManager,
            )

            if (showProSheet) {
                UpgradeProBottomSheet(
                    billingManager = billingManager,
                    onDismissRequest = { showProSheet = false },
                    source = "cloud_vault",
                )
            }
        }
    }
}
