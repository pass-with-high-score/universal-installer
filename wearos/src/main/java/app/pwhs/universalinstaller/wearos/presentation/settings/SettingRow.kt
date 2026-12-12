package app.pwhs.universalinstaller.wearos.presentation.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.presentation.theme.UniversalInstallerTheme

/** A settings entry. [onClick] null makes it read-only, for rows that only report a value. */
@Composable
fun SettingRow(
    title: String,
    summary: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    transformation: SurfaceTransformation? = null,
) {
    FilledTonalButton(
        onClick = onClick ?: {},
        enabled = onClick != null,
        modifier = modifier.fillMaxWidth(),
        transformation = transformation,
        icon = iconRes?.let { res ->
            {
                Icon(
                    painter = painterResource(res),
                    contentDescription = null,
                )
            }
        },
        label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = {
            Text(
                text = summary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@WearPreviewDevices
@Composable
private fun SettingRowPreview() {
    UniversalInstallerTheme {
        SettingRow(
            title = "Storage",
            summary = "Queue 119 MB · 2.4 GB free",
            onClick = {},
            iconRes = R.drawable.ic_storage,
        )
    }
}

@WearPreviewDevices
@Composable
private fun SettingRowReadOnlyPreview() {
    UniversalInstallerTheme {
        SettingRow(
            title = "About",
            summary = "1.12.0 (1035)",
            onClick = null,
            iconRes = R.drawable.ic_info,
        )
    }
}
