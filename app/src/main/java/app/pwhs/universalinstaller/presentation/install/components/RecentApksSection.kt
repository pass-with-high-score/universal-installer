package app.pwhs.universalinstaller.presentation.install.components

import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pwhs.core.install.BaseApkExtractor
import app.pwhs.core.install.BundleArchiveFallbackReader
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.install.ApkScanner
import app.pwhs.universalinstaller.presentation.install.FoundPackageFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class RecentApkUiItem(
    val file: FoundPackageFile,
    val label: String,
    val icon: ImageBitmap?,
)

/**
 * In-memory cache so scrolling [RecentApksSection] out of a LazyColumn viewport and back in
 * restores items on the very first frame (no hide/re-appear flicker or scroll jump).
 */
private object RecentApksCache {
    @Volatile
    var items: List<RecentApkUiItem> = emptyList()
}

@Composable
fun RecentApksSection(
    isUnlocked: Boolean,
    onPick: (FoundPackageFile) -> Unit,
    onRequirePro: () -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var recentItems by remember { mutableStateOf(RecentApksCache.items) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(refreshTick) {
        val loaded = if (ApkScanner.hasAllFilesAccess(context)) {
            withContext(Dispatchers.IO) {
                val files = runCatching { ApkScanner.scanRecent(context, limit = 8) }.getOrDefault(emptyList())
                val cached = RecentApksCache.items
                if (cached.size == files.size && cached.map { it.file } == files) {
                    cached
                } else {
                    val pm = context.packageManager
                    val cacheDir = context.cacheDir
                    val deviceDpi = context.resources.displayMetrics.densityDpi
                    val cachedByFile = cached.associateBy { it.file }
                    files.map { file -> cachedByFile[file] ?: loadApkVisual(pm, cacheDir, deviceDpi, file) }
                }
            }
        } else {
            emptyList()
        }
        RecentApksCache.items = loaded
        recentItems = loaded
    }

    if (recentItems.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.install_recent_apks_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!isUnlocked) {
                    Surface(
                        onClick = onRequirePro,
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WorkspacePremium,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "PRO",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
            }
            TextButton(
                onClick = onSeeAll,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = stringResource(R.string.install_recent_apks_see_all),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(recentItems, key = { it.file.path }) { item ->
                val shape = RoundedCornerShape(16.dp)
                Surface(
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .width(78.dp)
                        .clip(shape)
                        .clickable {
                            if (isUnlocked) onPick(item.file) else onRequirePro()
                        },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (item.icon != null) {
                                Image(
                                    bitmap = item.icon,
                                    contentDescription = item.label,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    Icon(
                                        imageVector = if (item.file.extension == "apk") {
                                            Icons.Rounded.Android
                                        } else {
                                            Icons.Rounded.FolderZip
                                        },
                                        contentDescription = item.label,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                            if (!isUnlocked) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(18.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(3.dp),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun loadApkVisual(
    pm: PackageManager,
    cacheDir: File,
    deviceDpi: Int,
    file: FoundPackageFile,
): RecentApkUiItem {
    val fallbackLabel = file.name.substringBeforeLast('.')
    if (file.extension == "apk") {
        return readSingleApkVisual(pm, file, file.path, fallbackLabel)
    }
    return readBundleVisual(pm, cacheDir, deviceDpi, file, fallbackLabel)
}

private fun readSingleApkVisual(
    pm: PackageManager,
    file: FoundPackageFile,
    apkPath: String,
    fallbackLabel: String,
    splitPaths: List<String> = emptyList(),
): RecentApkUiItem {
    val pkgInfo = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION") pm.getPackageArchiveInfo(apkPath, 0)
        }
    }.getOrNull()

    val appInfo = pkgInfo?.applicationInfo?.apply {
        sourceDir = apkPath
        publicSourceDir = apkPath
        if (splitPaths.isNotEmpty()) {
            val arr = splitPaths.toTypedArray()
            splitSourceDirs = arr
            splitPublicSourceDirs = arr
        }
    }
    val label = appInfo?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
        ?.takeIf { it.isNotBlank() }
        ?: fallbackLabel
    val icon = appInfo?.let {
        runCatching { it.loadIcon(pm).toBitmap(128, 128).asImageBitmap() }.getOrNull()
    }
    return RecentApkUiItem(file = file, label = label, icon = icon)
}

private fun readBundleVisual(
    pm: PackageManager,
    cacheDir: File,
    deviceDpi: Int,
    file: FoundPackageFile,
    fallbackLabel: String,
): RecentApkUiItem {
    return runCatching {
        ZipFile(file.path).use { zip ->
            val entries = zip.entries().asSequence().filterNot { it.isDirectory }.toList()

            // Fast path: XAPK / APKM often ships a root icon.png directly in the archive.
            val iconEntry = entries.firstOrNull {
                val lower = it.name.substringAfterLast('/').lowercase(Locale.US)
                lower == "icon.png" || lower == "icon.webp"
            }
            val fastIcon = iconEntry?.let { entry ->
                runCatching {
                    zip.getInputStream(entry).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
                }.getOrNull()
            }
            if (fastIcon != null) {
                val bundleLabel = BundleArchiveFallbackReader.readBundleMetadata(File(file.path))
                    ?.appName?.takeIf { it.isNotBlank() } ?: fallbackLabel
                return@use RecentApkUiItem(file = file, label = bundleLabel, icon = fastIcon)
            }

            // Extract base.apk (or first non-split APK) to a temporary file and read via PackageManager.
            val baseEntry = entries.firstOrNull {
                it.name.substringAfterLast('/').equals("base.apk", ignoreCase = true)
            } ?: entries.firstOrNull {
                val lower = it.name.substringAfterLast('/').lowercase(Locale.US)
                lower.endsWith(".apk") && !lower.startsWith("split_") && !lower.startsWith("config.")
            } ?: return@use RecentApkUiItem(file = file, label = fallbackLabel, icon = null)

            val densityEntry = BaseApkExtractor.selectBestDensitySplitName(
                entries.map { it.name },
                deviceDpi,
            )?.let { target -> entries.firstOrNull { it.name == target } }

            val stamp = System.nanoTime()
            val tempApk = File(cacheDir, "recent_icon_${stamp}.apk")
            val tempDensityApk = densityEntry?.let { File(cacheDir, "recent_icon_density_${stamp}.apk") }
            try {
                zip.getInputStream(baseEntry).use { input ->
                    tempApk.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
                }
                val splitPaths = if (densityEntry != null && tempDensityApk != null) {
                    val copied = runCatching {
                        zip.getInputStream(densityEntry).use { input ->
                            tempDensityApk.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
                        }
                        tempDensityApk.exists() && tempDensityApk.length() > 0L
                    }.getOrDefault(false)
                    if (copied) listOf(tempDensityApk.absolutePath) else emptyList()
                } else {
                    emptyList()
                }
                readSingleApkVisual(pm, file, tempApk.absolutePath, fallbackLabel, splitPaths)
            } finally {
                runCatching { tempApk.delete() }
                runCatching { tempDensityApk?.delete() }
            }
        }
    }.getOrElse {
        RecentApkUiItem(file = file, label = fallbackLabel, icon = null)
    }
}
