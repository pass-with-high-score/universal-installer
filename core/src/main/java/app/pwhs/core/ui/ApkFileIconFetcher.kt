package app.pwhs.core.ui

import android.content.Context
import androidx.core.graphics.drawable.toBitmap
import app.pwhs.core.install.BaseApkExtractor
import app.pwhs.core.install.BundleArchiveFallbackReader
import app.pwhs.core.install.isBundleFileName
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@JvmInline
value class ApkFileIconData(val path: String)

class ApkFileIconFetcher(
    private val data: ApkFileIconData,
    private val context: Context,
) : Fetcher {
    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val file = File(data.path)
        if (file.name.isBundleFileName()) {
            val fastBitmap = BundleArchiveFallbackReader.decodeBundleIcon(file, maxSizePx = 192)
            if (fastBitmap != null) {
                return@withContext ImageFetchResult(
                    image = fastBitmap.asImage(),
                    isSampled = false,
                    dataSource = DataSource.DISK,
                )
            }
        }

        val extracted = BaseApkExtractor.pathForParsing(
            context = context,
            apkPath = data.path,
            prefix = "temp_icon",
            includeDensitySplit = true,
        ) ?: return@withContext null
        val pathForParsing = extracted.path

        try {
            val pm = context.packageManager
            val pi = pm.getPackageArchiveInfo(pathForParsing, 0) ?: return@withContext null
            val appInfo = pi.applicationInfo ?: return@withContext null
            extracted.applyTo(appInfo)

            val drawable = appInfo.loadIcon(pm)
            val bitmap = drawable.toBitmap(192, 192)
            ImageFetchResult(
                image = bitmap.asImage(),
                isSampled = false,
                dataSource = DataSource.DISK,
            )
        } catch (e: Exception) {
            null
        } finally {
            extracted.cleanup()
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<ApkFileIconData> {
        override fun create(data: ApkFileIconData, options: Options, imageLoader: ImageLoader): Fetcher {
            return ApkFileIconFetcher(data, context)
        }
    }
}
