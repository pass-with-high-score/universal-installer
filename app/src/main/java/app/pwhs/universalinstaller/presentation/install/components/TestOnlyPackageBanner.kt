package app.pwhs.universalinstaller.presentation.install.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.setting.InstallMode
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import app.pwhs.universalinstaller.presentation.setting.SettingActivity
import kotlinx.coroutines.launch

@Composable
fun TestOnlyPackageBanner(
    isTestOnly: Boolean,
    onChangeEngine: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (!isTestOnly) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by context.dataStore.data.collectAsState(initial = null)
    val mode = resolveActiveInstallMode(prefs)
    val capabilities = resolveModeCapabilities(mode)
    val allowTest = readModeAdvancedOptions(prefs, mode, "").allowTest
    val allowTestLabel = stringResource(R.string.dialog_menu_allow_test)

    val isReady = capabilities.supportsAllowTest && allowTest
    val containerColor = if (isReady) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
    }
    val contentColor = if (isReady) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            color = contentColor.copy(alpha = 0.25f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.Science,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.apk_test_only_title),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )
                    val subtitle = when {
                        isReady -> stringResource(R.string.apk_test_only_enabled_desc, allowTestLabel)
                        capabilities.supportsAllowTest ->
                            stringResource(R.string.apk_test_only_enable_desc, allowTestLabel)
                        else -> stringResource(R.string.apk_test_only_requires_privileged_desc, allowTestLabel)
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.85f),
                    )
                }
                if (capabilities.supportsAllowTest) {
                    Switch(
                        checked = allowTest,
                        onCheckedChange = { enabled ->
                            val key = if (mode == InstallMode.SHIZUKU) {
                                PreferencesKeys.SHIZUKU_ALLOW_TEST
                            } else {
                                PreferencesKeys.ROOT_ALLOW_TEST
                            }
                            scope.launch {
                                context.dataStore.edit { it[key] = enabled }
                            }
                        },
                    )
                }
            }
            if (!capabilities.supportsAllowTest) {
                FilledTonalButton(
                    onClick = {
                        if (onChangeEngine != null) {
                            onChangeEngine()
                        } else {
                            context.startActivity(Intent(context, SettingActivity::class.java))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_change_installer_engine),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
