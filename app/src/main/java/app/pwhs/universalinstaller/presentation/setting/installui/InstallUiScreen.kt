package app.pwhs.universalinstaller.presentation.setting.installui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.core.presentation.adaptive.AdaptiveTwoPane
import app.pwhs.core.presentation.adaptive.LocalAdaptiveLayoutInfo
import app.pwhs.core.presentation.adaptive.MaxWidthContainer
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ExternalOpenMode
import app.pwhs.universalinstaller.domain.model.InstallUiStyle
import app.pwhs.universalinstaller.presentation.setting.SettingViewModel
import app.pwhs.universalinstaller.presentation.setting.components.SettingsCardGroup
import app.pwhs.universalinstaller.presentation.setting.components.SettingsNavRow
import app.pwhs.universalinstaller.presentation.setting.components.SettingsSegmentedCard
import app.pwhs.universalinstaller.presentation.setting.components.SettingsSwitchRow
import org.koin.androidx.compose.koinViewModel

/**
 * Everything about how the installer *looks* and how it asks, split out of Settings > Installation.
 *
 * That section had grown to ten controls in four idioms — segmented buttons, switches, radios and
 * thumbnails — in one scrolling run. Worse, two of them decided the same thing ("Don't ask, just
 * install" against the auto-confirm switch) and one applied only to a mode the user might not have
 * picked, with nothing on screen saying so. Splitting the appearance questions out leaves the
 * Installation section to the engine and lets the real dependencies show as nesting.
 */
@Composable
fun InstallUiScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val externalOpenMode by viewModel.externalOpenMode.collectAsState()
    val installUiStyle by viewModel.installUiStyle.collectAsState()
    val context = LocalContext.current

    InstallUiContent(
        modifier = modifier,
        mode = externalOpenMode,
        style = installUiStyle,
        autoConfirm = uiState.autoConfirmExternalInstall,
        autoApprove = uiState.autoApproveCallerApps,
        autoApproveCount = uiState.autoApproveCount,
        autoApproveBlockTrackers = uiState.autoApproveBlockTrackers,
        showDownloadTab = uiState.showDownloadTab,
        onModeChange = viewModel::setExternalOpenMode,
        onStyleChange = viewModel::setInstallUiStyle,
        onAutoConfirmChange = viewModel::setAutoConfirmExternalInstall,
        onAutoApproveChange = viewModel::setAutoApproveEnabled,
        onAutoApproveBlockTrackersChange = viewModel::setAutoApproveBlockTrackers,
        onShowDownloadTabChange = viewModel::setShowDownloadTab,
        onBack = { (context as? android.app.Activity)?.finish() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstallUiContent(
    modifier: Modifier = Modifier,
    mode: ExternalOpenMode = ExternalOpenMode.Dialog,
    style: InstallUiStyle = InstallUiStyle.Dialog,
    autoConfirm: Boolean = false,
    autoApprove: Boolean = false,
    autoApproveCount: Int = 0,
    autoApproveBlockTrackers: Boolean = false,
    showDownloadTab: Boolean = true,
    onModeChange: (ExternalOpenMode) -> Unit = {},
    onStyleChange: (InstallUiStyle) -> Unit = {},
    onAutoConfirmChange: (Boolean) -> Unit = {},
    onAutoApproveChange: (Boolean) -> Unit = {},
    onAutoApproveBlockTrackersChange: (Boolean) -> Unit = {},
    onShowDownloadTabChange: (Boolean) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // The card only exists in this mode, so everything about where it sits belongs to it.
    val cardIsShown = mode == ExternalOpenMode.Dialog
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current

    val context = LocalContext.current

    val optionsItems: LazyListScope.() -> Unit = {
        item {
            SettingsCardGroup(
                title = stringResource(R.string.setting_external_open_title),
                items = EXTERNAL_OPEN_OPTIONS.map { option ->
                    {
                        ModeRow(
                            title = stringResource(option.titleRes),
                            description = stringResource(option.descriptionRes),
                            selected = option.mode == mode,
                            onSelect = { if (option.mode != mode) onModeChange(option.mode) },
                        )
                    }
                },
            )
        }

        // Nested, and gone entirely for the two modes that draw no card — which is what makes
        // the old contradiction with auto-confirm disappear instead of needing explaining.
        item {
            AnimatedVisibility(visible = cardIsShown) {
                SettingsCardGroup(
                    title = stringResource(R.string.install_ui_card_group),
                    items = listOf(
                        {
                            SettingsSegmentedCard {
                                CardPositionPicker(
                                    current = style,
                                    onChange = onStyleChange,
                                )
                            }
                        },
                        {
                            SettingsSwitchRow(
                                title = stringResource(R.string.setting_auto_confirm_title),
                                subtitle = stringResource(R.string.install_ui_auto_confirm_sub),
                                checked = autoConfirm,
                                onCheckedChange = onAutoConfirmChange,
                            )
                        },
                    ),
                )
            }
        }

        // Auto-approve section — always visible regardless of mode
        item {
            val autoApproveTitle = stringResource(R.string.setting_auto_approve_title)
            val autoApproveItems = buildList<@Composable () -> Unit> {
                add {
                    SettingsSwitchRow(
                        title = autoApproveTitle,
                        subtitle = stringResource(R.string.setting_auto_approve_subtitle),
                        checked = autoApprove,
                        onCheckedChange = onAutoApproveChange,
                    )
                }
                if (autoApprove) {
                    val subtitle = if (autoApproveCount > 0) {
                        stringResource(R.string.setting_auto_approve_count, autoApproveCount)
                    } else {
                        stringResource(R.string.setting_auto_approve_none)
                    }
                    add {
                        SettingsNavRow(
                            title = stringResource(R.string.setting_auto_approve_apps_title),
                            subtitle = subtitle,
                            icon = Icons.Rounded.TaskAlt,
                            iconTint = MaterialTheme.colorScheme.primary,
                            onClick = {
                                context.startActivity(
                                    android.content.Intent(
                                        context,
                                        app.pwhs.universalinstaller.presentation.setting.autoapprove.AutoApproveActivity::class.java,
                                    )
                                )
                            },
                        )
                    }
                    add {
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_auto_approve_block_trackers_title),
                            subtitle = stringResource(R.string.setting_auto_approve_block_trackers_subtitle),
                            checked = autoApproveBlockTrackers,
                            onCheckedChange = onAutoApproveBlockTrackersChange,
                        )
                    }
                }
            }
            SettingsCardGroup(
                title = autoApproveTitle,
                items = autoApproveItems,
            )
        }

        item {
            SettingsCardGroup(
                title = "",
                items = listOf(
                    {
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_show_download_tab_title),
                            subtitle = stringResource(R.string.setting_show_download_tab_subtitle),
                            checked = showDownloadTab,
                            onCheckedChange = onShowDownloadTabChange,
                        )
                    },
                ),
            )
        }
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.install_ui_screen_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { innerPadding ->
        if (adaptiveInfo.useTwoPane) {
            AdaptiveTwoPane(
                firstWeight = 0.44f,
                showDividerWhenFlat = false,
                modifier = Modifier
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .fillMaxSize(),
                first = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                .heightIn(min = 340.dp),
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            ),
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = 1.2f
                                        scaleY = 1.2f
                                    },
                                ) {
                                    InstallUiPreview(mode = mode, style = style)
                                }
                            }
                        }
                    }
                },
                second = {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        content = optionsItems,
                    )
                },
            )
        } else {
            MaxWidthContainer(
                maxWidth = 680.dp,
                modifier = Modifier
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    // The answer to "what will this look like", shown rather than named.
                    item { InstallUiPreview(mode = mode, style = style) }
                    optionsItems()
                }
            }
        }
    }
}

private data class ExternalOpenOption(
    val mode: ExternalOpenMode,
    val titleRes: Int,
    val descriptionRes: Int,
)

private val EXTERNAL_OPEN_OPTIONS = listOf(
    ExternalOpenOption(
        ExternalOpenMode.Dialog,
        R.string.setting_external_open_dialog,
        R.string.setting_external_open_dialog_sub,
    ),
    ExternalOpenOption(
        ExternalOpenMode.Notification,
        R.string.setting_external_open_notification,
        R.string.setting_external_open_notification_sub,
    ),
    ExternalOpenOption(
        ExternalOpenMode.AutoNotification,
        R.string.setting_external_open_auto_notification,
        R.string.setting_external_open_auto_notification_sub,
    ),
)

@Composable
private fun ModeRow(
    title: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    SettingsSegmentedCard(
        selected = selected,
        onClick = onSelect,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .semantics { role = Role.RadioButton },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}


