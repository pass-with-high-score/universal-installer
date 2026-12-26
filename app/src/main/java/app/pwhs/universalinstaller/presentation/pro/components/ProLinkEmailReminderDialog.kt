package app.pwhs.universalinstaller.presentation.pro.components

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.R
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.window.DialogProperties

/**
 * Tracks exponential backoff (2d -> 4d -> 8d -> 16d -> 32d -> 64d) for reminding
 * Google Play Pro users who haven't linked a Cloud Sync email yet.
 */
object ProLinkEmailReminderHelper {
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val MAX_BACKOFF_SHIFT = 5 // 2 shl 5 = 64 days max interval

    suspend fun shouldShow(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.dataStore.data.first()
        val isPro = prefs[SharedPrefsKeys.IS_PRO_USER] == true
        val isPlayPro = prefs[SharedPrefsKeys.IS_PLAY_PRO] == true
        val isSignedIn = !prefs[SharedPrefsKeys.SYNC_TOKEN].isNullOrBlank() ||
            !prefs[SharedPrefsKeys.SYNC_EMAIL].isNullOrBlank()
        if (!isPro || !isPlayPro || isSignedIn) return false

        val nextPromptAt = prefs[SharedPrefsKeys.PRO_LINK_EMAIL_NEXT_PROMPT_AT] ?: 0L
        return nowMs >= nextPromptAt
    }

    /**
     * Snoozes the reminder using exponential backoff:
     * 1st dismiss -> 2 days, 2nd -> 4 days, 3rd -> 8 days, 4th -> 16 days, ...
     */
    suspend fun recordDismissed(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            val count = (prefs[SharedPrefsKeys.PRO_LINK_EMAIL_DISMISS_COUNT] ?: 0).coerceAtLeast(0)
            val delayDays = 2L shl count.coerceAtMost(MAX_BACKOFF_SHIFT)
            prefs[SharedPrefsKeys.PRO_LINK_EMAIL_DISMISS_COUNT] = count + 1
            prefs[SharedPrefsKeys.PRO_LINK_EMAIL_NEXT_PROMPT_AT] = nowMs + delayDays * DAY_MS
        }
    }
}

@Composable
fun ProLinkEmailReminderDialog(
    onLinkEmail: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        icon = {
            Icon(
                imageVector = Icons.Rounded.CloudSync,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
        },
        title = {
            Text(
                text = stringResource(R.string.pro_link_email_reminder_title),
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.pro_link_email_reminder_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(onClick = onLinkEmail) {
                Text(text = stringResource(R.string.pro_link_email_reminder_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.pro_link_email_reminder_later))
            }
        },
    )
}
