package app.pwhs.universalinstaller.presentation.setting.sections

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import kotlinx.coroutines.flow.map
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.composable.SettingsSection
import app.pwhs.universalinstaller.presentation.setting.components.SearchableItem
import app.pwhs.universalinstaller.presentation.setting.components.matchesQuery
import app.pwhs.universalinstaller.presentation.setting.virustotal.VirusTotalSettingActivity

internal fun LazyListScope.AdvancedSection(
    q: String,
    advancedLabels: List<String>,
    securityScanDisabled: Boolean,
    onToggleSecurityScan: (Boolean) -> Unit = {},
) {
    if (matchesQuery(q, advancedLabels)) item {
        val context = LocalContext.current
        SettingsSection(
            title = stringResource(R.string.setting_section_advanced),
            icon = Icons.Rounded.SettingsSuggest,
        ) {
            SearchableItem(
                q,
                stringResource(R.string.setting_advanced_security_title),
                "appshield virusdetec virustotal scan malware security bao mat ma doc nguy hiem api key fallback",
            ) {
                ListItem(
                    headlineContent = {
                        Text(
                            text = stringResource(R.string.setting_advanced_security_title),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    supportingContent = {
                        Text(
                            text = if (securityScanDisabled) {
                                stringResource(R.string.setting_advanced_security_desc_disabled)
                            } else {
                                stringResource(R.string.setting_advanced_security_desc_enabled)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    leadingContent = {
                        val primaryScanner by remember(context) {
                            context.dataStore.data.map { SharedPrefsKeys.getPrimaryScannerId(it) }
                        }.collectAsState(initial = "virusdetec")
                        val logoRes = if (primaryScanner == "virustotal") {
                            app.pwhs.core.R.drawable.ic_virustotal_logo
                        } else {
                            app.pwhs.core.R.drawable.ic_virusdetec_logo
                        }
                        Icon(
                            painter = painterResource(logoRes),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    },
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(context, VirusTotalSettingActivity::class.java))
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}
