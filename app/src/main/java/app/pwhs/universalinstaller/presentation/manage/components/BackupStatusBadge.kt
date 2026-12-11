package app.pwhs.universalinstaller.presentation.manage

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.manage.util.BackupVersionStatus

@Composable
internal fun BackupStatusBadge(status: BackupVersionStatus) {
    val (labelRes, bg, fg) = when (status) {
        BackupVersionStatus.Unknown -> return
        BackupVersionStatus.SameVersion -> Triple(
            R.string.backup_status_same,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        BackupVersionStatus.NewerThanInstalled -> Triple(
            R.string.backup_status_newer,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        BackupVersionStatus.OlderThanInstalled -> Triple(
            R.string.backup_status_older,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        BackupVersionStatus.NotInstalled -> Triple(
            R.string.backup_status_not_installed,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
