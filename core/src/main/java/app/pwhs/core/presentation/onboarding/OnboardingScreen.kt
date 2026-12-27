package app.pwhs.core.presentation.onboarding

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import app.pwhs.core.presentation.adaptive.LocalAdaptiveLayoutInfo
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.pwhs.core.R
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.core.telemetry.TelemetryEvents
import app.pwhs.core.util.PermissionMonitor
import app.pwhs.core.util.PermissionSettingsHelper
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.Policy

/**
 * Shared onboarding screen for both Mobile and TV.
 *
 * @param showXiaomiTip inserts an extra page warning about MIUI/HyperOS optimization silently
 *   blocking installs (issue #104). Callers gate it on [DeviceCompat.isXiaomi]; TV leaves it off
 *   because the toggle doesn't exist on Xiaomi's TV builds.
 * @param showAnalyticsConsent inserts a page offering to turn anonymous reporting off. Callers
 *   pass true only on a build that has reporting to offer, which today is the phone app's `play`
 *   flavor; every other build has nothing to consent to and must not be asked.
 */
@Composable
fun OnboardingScreen(
    onFinish: () -> Unit,
    showAnalyticsConsent: Boolean = false,
    onRestoreBackup: (() -> Unit)? = null,
    showXiaomiTip: Boolean = false,
    startAtPermissionPage: Boolean = false,
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity

    val storedPrefs by context.dataStore.data.collectAsState(initial = null)

    val pages = buildList {
        add(
            OnboardingPage(
                icon = Icons.Rounded.MoveToInbox,
                title = stringResource(R.string.onboarding_page1_title),
                description = stringResource(R.string.onboarding_page1_desc),
                badgeType = OnboardingBadgeType.INSTALL,
            )
        )
        add(
            OnboardingPage(
                icon = Icons.Rounded.Devices,
                title = stringResource(R.string.onboarding_devices_title),
                description = stringResource(R.string.onboarding_devices_desc),
                badgeType = OnboardingBadgeType.DEVICES,
                deviceSupportList = true,
            )
        )
        if (showAnalyticsConsent) {
            add(
                OnboardingPage(
                    icon = Icons.Rounded.Insights,
                    title = stringResource(R.string.onboarding_analytics_title),
                    description = stringResource(R.string.onboarding_analytics_desc),
                    badgeType = OnboardingBadgeType.ANALYTICS,
                    analyticsToggle = true,
                )
            )
        }
        // Must stay last: PageContent keys the permission UI off `page == pages.lastIndex`.
        add(
            OnboardingPage(
                icon = Icons.Rounded.Policy,
                title = stringResource(R.string.onboarding_page3_title),
                description = stringResource(R.string.onboarding_page3_desc),
                badgeType = OnboardingBadgeType.PERMISSION,
            )
        )
    }
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = if (startAtPermissionPage) pages.lastIndex else 0,
        pageCount = { pages.size },
    )
    val onboardingStartTime = remember { System.currentTimeMillis() }
    var isCompleting by remember { mutableStateOf(false) }

    var analyticsEnabled by remember { mutableStateOf(true) }

    LaunchedEffect(storedPrefs) {
        val prefs = storedPrefs ?: return@LaunchedEffect
        prefs[SharedPrefsKeys.ANALYTICS_ENABLED]?.let { analytics ->
            analyticsEnabled = analytics
        }
    }

    // Track install permission state — refreshes on resume
    var hasInstallPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.packageManager.canRequestPackageInstalls()
            } else true
        )
    }

    LaunchedEffect(Unit) {
        AnalyticsHelper.logOnboardingStart()
    }

    LaunchedEffect(pagerState.currentPage) {
        AnalyticsHelper.logOnboardingPageView(pagerState.currentPage + 1)
    }

    LifecycleResumeEffect(Unit) {
        val wasGranted = hasInstallPermission
        val nowGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
        if (!wasGranted && nowGranted) {
            AnalyticsHelper.logPermissionResult(
                permissionName = TelemetryEvents.PERM_INSTALL_UNKNOWN_APPS,
                granted = true
            )
        }
        hasInstallPermission = nowGranted
        PermissionMonitor.stop()
        onPauseOrDispose {}
    }

    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val contentMaxWidth = when {
        adaptiveInfo.useTwoPane -> 960.dp
        adaptiveInfo.isMedium -> 560.dp
        else -> 600.dp
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = contentMaxWidth)
                .padding(horizontal = if (adaptiveInfo.useTwoPane) 32.dp else 24.dp, vertical = 16.dp),
        ) {
            // Top action bar: Restore backup (if available) + Skip button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onRestoreBackup != null) {
                    TextButton(onClick = onRestoreBackup) {
                        Icon(
                            Icons.Rounded.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.onboarding_restore_action))
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                if (pagerState.currentPage < pages.lastIndex) {
                    TextButton(onClick = {
                        AnalyticsHelper.logOnboardingSkipped(pageIndex = pagerState.currentPage + 1)
                        scope.launch {
                            context.dataStore.edit {
                                it[SharedPrefsKeys.ONBOARDING_SKIPPED] = true
                            }
                            pagerState.animateScrollToPage(pages.lastIndex)
                        }
                    }) {
                        Text(stringResource(R.string.onboarding_skip))
                    }
                }
            }

            // Pager content
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { page ->
                val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                PageContent(
                    pageOffset = pageOffset,
                    pageIndex = page,
                    totalPages = pages.size,
                    analyticsEnabled = analyticsEnabled,
                    onAnalyticsEnabledChange = { enabled ->
                        analyticsEnabled = enabled
                        scope.launch {
                            context.dataStore.edit { prefs ->
                                prefs[SharedPrefsKeys.ANALYTICS_ENABLED] = enabled
                            }
                        }
                    },
                    page = pages[page],
                    isPermissionPage = page == pages.lastIndex,
                    hasPermission = hasInstallPermission,
                    onRequestPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            AnalyticsHelper.logPermissionRequested(
                                permissionName = TelemetryEvents.PERM_INSTALL_UNKNOWN_APPS,
                                source = TelemetryEvents.SOURCE_ONBOARDING
                            )
                            if (activity != null) {
                                PermissionMonitor.start(activity) {
                                    val granted = context.packageManager.canRequestPackageInstalls()
                                    if (granted) {
                                        AnalyticsHelper.logPermissionResult(
                                            permissionName = TelemetryEvents.PERM_INSTALL_UNKNOWN_APPS,
                                            granted = true
                                        )
                                    }
                                    granted
                                }
                            }
                            PermissionSettingsHelper.openInstallPermission(context)
                        }
                    },
                )
            }

            // Page indicator + navigation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Dots
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(pages.size) { index ->
                        val isSelected = pagerState.currentPage == index
                        val color by animateColorAsState(
                            targetValue = if (isSelected)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.outlineVariant,
                            animationSpec = tween(200),
                            label = "dot",
                        )
                        Surface(
                            modifier = Modifier.size(if (isSelected) 24.dp else 8.dp, 8.dp),
                            shape = CircleShape,
                            color = color,
                        ) {}
                    }
                }

                // Next / Get Started button
                val buttonHeight = if (adaptiveInfo.useTwoPane) 48.dp else 40.dp
                val buttonPadding = if (adaptiveInfo.useTwoPane) {
                    PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                } else {
                    ButtonDefaults.ContentPadding
                }
                if (pagerState.currentPage < pages.lastIndex) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        },
                        modifier = Modifier.heightIn(min = buttonHeight),
                        contentPadding = buttonPadding,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(stringResource(R.string.onboarding_next))
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    Button(
                        enabled = !isCompleting,
                        onClick = {
                            if (isCompleting) return@Button
                            isCompleting = true
                            scope.launch {
                                val durationSec = ((System.currentTimeMillis() - onboardingStartTime) / 1000L).coerceAtLeast(0L)
                                AnalyticsHelper.logOnboardingComplete(
                                    stepCount = pages.size,
                                    durationSec = durationSec,
                                )
                                context.dataStore.edit {
                                    it[SharedPrefsKeys.ONBOARDING_COMPLETED] = true
                                    it[SharedPrefsKeys.ONBOARDING_SKIPPED] = false
                                }
                                onFinish()
                            }
                        },
                        modifier = Modifier.heightIn(min = buttonHeight),
                        contentPadding = buttonPadding,
                    ) {
                        Text(stringResource(R.string.onboarding_get_started))
                    }
                }
            }
        }
        }
    }
}
