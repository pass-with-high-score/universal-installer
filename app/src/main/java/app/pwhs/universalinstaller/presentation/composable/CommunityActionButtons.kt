package app.pwhs.universalinstaller.presentation.composable

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.core.util.openUriSafely
import app.pwhs.universalinstaller.R

private const val TELEGRAM_CHAT_URL = "https://t.me/blockads_android_chat"
private const val TELEGRAM_CHANNEL_URL = "https://t.me/blockads_android"
private const val GITHUB_URL = "https://github.com/pass-with-high-score/universal-installer"

/**
 * Top-left header action buttons linking to the Telegram community/channel and GitHub repository.
 */
@Composable
fun CommunityActionButtons(
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var showTelegramMenu by remember { mutableStateOf(false) }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            IconButton(
                onClick = { showTelegramMenu = true },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_telegram),
                    contentDescription = stringResource(R.string.setting_telegram_title),
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            DropdownMenu(
                expanded = showTelegramMenu,
                onDismissRequest = { showTelegramMenu = false },
            ) {
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = stringResource(R.string.setting_telegram_channel_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(R.string.setting_telegram_channel_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_telegram),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = {
                        showTelegramMenu = false
                        uriHandler.openUriSafely(context, TELEGRAM_CHANNEL_URL)
                    },
                )
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = stringResource(R.string.setting_telegram_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(R.string.setting_telegram_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_telegram),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = {
                        showTelegramMenu = false
                        uriHandler.openUriSafely(context, TELEGRAM_CHAT_URL)
                    },
                )
            }
        }
        IconButton(
            onClick = { uriHandler.openUriSafely(context, GITHUB_URL) },
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_github),
                contentDescription = stringResource(R.string.setting_github_title),
                modifier = Modifier.size(22.dp),
                tint = LocalContentColor.current,
            )
        }
    }
}
