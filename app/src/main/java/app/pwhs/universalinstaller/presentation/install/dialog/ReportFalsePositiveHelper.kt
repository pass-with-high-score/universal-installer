package app.pwhs.universalinstaller.presentation.install.dialog

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.core.graphics.drawable.toBitmap
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.util.AppIconData
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val QUICK_REASON_RES_MALICIOUS = listOf(
    R.string.fp_preset_open_source,
    R.string.fp_preset_official_site,
    R.string.fp_preset_safe_mod,
    R.string.fp_preset_utility_tool,
)

internal val QUICK_REASON_RES_SUSPICIOUS = listOf(
    R.string.fp_preset_normal_permissions,
    R.string.fp_preset_open_source,
    R.string.fp_preset_official_site,
    R.string.fp_preset_safe_mod,
)

internal val QUICK_REASON_RES_SAFE = listOf(
    R.string.fn_preset_malware,
    R.string.fn_preset_adware,
    R.string.fn_preset_impersonation,
    R.string.fn_preset_permissions,
)

internal fun presetResToCategory(resId: Int): String = when (resId) {
    R.string.fp_preset_open_source -> "open_source"
    R.string.fp_preset_official_site -> "official_site"
    R.string.fp_preset_safe_mod -> "safe_mod"
    R.string.fp_preset_utility_tool -> "utility_tool"
    R.string.fp_preset_normal_permissions -> "normal_permissions"
    R.string.fn_preset_malware -> "malware"
    R.string.fn_preset_adware -> "adware"
    R.string.fn_preset_impersonation -> "impersonation"
    R.string.fn_preset_permissions -> "suspicious_permissions"
    else -> ""
}

internal fun resolveInstallSource(context: Context, packageName: String): String {
    if (packageName.isBlank()) return ""
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(packageName).installingPackageName.orEmpty()
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(packageName).orEmpty()
        }
    }.getOrDefault("")
}

@Composable
internal fun FpTargetAppCard(
    appName: String,
    packageName: String,
    sha256: String,
    verdictLabel: String?,
    riskScore: Int?,
    appIcon: Drawable? = null,
    sampleFilePath: String? = null,
) {
    val context = LocalContext.current
    val resolvedBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = appIcon,
        key2 = sampleFilePath,
    ) {
        value = withContext(Dispatchers.IO) {
            if (appIcon != null) {
                runCatching { appIcon.toBitmap(96, 96).asImageBitmap() }.getOrNull()
            } else if (!sampleFilePath.isNullOrBlank()) {
                runCatching {
                    val pm = context.packageManager
                    val info = pm.getPackageArchiveInfo(sampleFilePath, 0)?.applicationInfo?.apply {
                        sourceDir = sampleFilePath
                        publicSourceDir = sampleFilePath
                    }
                    info?.loadIcon(pm)?.toBitmap(96, 96)?.asImageBitmap()
                }.getOrNull()
            } else {
                null
            }
        }
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val iconModifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(10.dp))
            val bitmap = resolvedBitmap
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = iconModifier,
                )
            } else if (packageName.isNotBlank()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(AppIconData(packageName))
                        .crossfade(true)
                        .build(),
                    contentDescription = null,
                    modifier = iconModifier,
                    loading = { FpFallbackAndroidIcon() },
                    error = { FpFallbackAndroidIcon() },
                    success = { SubcomposeAsyncImageContent() },
                )
            } else {
                FpFallbackAndroidIcon()
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appName.ifBlank { packageName },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (packageName.isNotBlank() && appName.isNotBlank()) {
                    Text(
                        text = packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (sha256.isNotBlank()) {
                    Text(
                        text = "SHA: ${sha256.take(16)}...",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!verdictLabel.isNullOrBlank() && riskScore != null) {
                    Text(
                        text = stringResource(R.string.fp_current_verdict_label, verdictLabel, riskScore),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (sha256.isNotBlank()) {
                IconButton(
                    onClick = {
                        val cm = context.getSystemService<ClipboardManager>()
                        cm?.setPrimaryClip(ClipData.newPlainText("SHA-256", sha256))
                        Toast.makeText(
                            context,
                            context.getString(R.string.virustotal_detail_sha256_copied),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.virustotal_detail_copy_sha256),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun FpFallbackAndroidIcon() {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Android,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun VtCounterBadge(
    label: String,
    count: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = "$label: $count",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
