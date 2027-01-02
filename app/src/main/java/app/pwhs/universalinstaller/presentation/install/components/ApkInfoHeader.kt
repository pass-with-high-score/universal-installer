package app.pwhs.universalinstaller.presentation.install.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.presentation.install.util.VersionDisplayFormatter

@Composable
fun ApkInfoHeader(
    apkInfo: ApkInfo,
    icon: ImageBitmap?,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isExpanded) {
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = apkInfo.appName,
                    modifier = Modifier
                        .size(80.dp)
                        .clip(MaterialTheme.shapes.large),
                )
                Spacer(Modifier.height(12.dp))
            } else {
                Icon(
                    imageVector = Icons.Rounded.Android,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                )
                Spacer(Modifier.height(12.dp))
            }
            Text(
                text = apkInfo.appName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = apkInfo.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = apkInfo.appName,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.medium),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Android,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = apkInfo.appName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val newVersionText = VersionDisplayFormatter.format(
                    versionName = apkInfo.versionName,
                    versionCode = apkInfo.versionCode,
                    prefixV = true,
                    fallbackWhenBlank = "?",
                )
                val isDowngrade = apkInfo.isUpdateInstalled &&
                    apkInfo.versionCode < (apkInfo.installedVersionCode ?: 0L)
                val versionText = if (apkInfo.isUpdateInstalled) {
                    val oldVersionText = VersionDisplayFormatter.format(
                        versionName = apkInfo.installedVersionName,
                        versionCode = apkInfo.installedVersionCode,
                        prefixV = true,
                        fallbackWhenBlank = "?",
                    )
                    "$oldVersionText → $newVersionText"
                } else {
                    newVersionText
                }
                Text(
                    text = versionText,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        isDowngrade -> MaterialTheme.colorScheme.error
                        apkInfo.isUpdateInstalled -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (apkInfo.isUpdateInstalled) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
