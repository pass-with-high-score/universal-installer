package app.pwhs.universalinstaller.presentation.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.core.R as CoreR
import app.pwhs.core.billing.BillingManager

/**
 * Full-screen paywall shown at the end of onboarding on the Play Store (`play`) flavor only.
 * Auto-skips if Google Play Billing reports unavailable (e.g., restricted regions / non-GMS).
 */
@Composable
fun OnboardingPaywallScreen(
    billingManager: BillingManager,
    onFinish: () -> Unit,
) {
    val isBillingAvailable by billingManager.isBillingAvailable.collectAsState()

    LaunchedEffect(isBillingAvailable) {
        if (!isBillingAvailable) {
            onFinish()
        }
    }

    BackHandler(onBack = onFinish)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onFinish) {
                        Text(stringResource(CoreR.string.onboarding_skip))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    ProPaywallFlow(
                        billingManager = billingManager,
                        onDismissRequest = onFinish,
                        source = "onboarding",
                    )
                }
            }
        }
    }
}
