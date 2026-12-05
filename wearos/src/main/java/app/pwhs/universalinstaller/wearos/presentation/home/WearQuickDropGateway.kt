package app.pwhs.universalinstaller.wearos.presentation.home

import android.content.Context
import app.pwhs.core.network.drop.QuickDropService

data class WearResolvedDrop(
    val dropId: String,
    val fileName: String,
    val fileSize: Long,
    val appName: String,
    val versionName: String,
    val downloadUrl: String,
)

data class WearQuickDropState(
    val isResolving: Boolean = false,
    val resolved: WearResolvedDrop? = null,
    val isDownloading: Boolean = false,
    val downloadProgressPct: Int = 0,
    val completedApkId: String? = null,
    val error: String? = null,
)

internal class WearQuickDropGateway(private val context: Context) {
    private val service by lazy { QuickDropService(context.applicationContext) }

    suspend fun resolveDrop(pinCode: String): Result<WearResolvedDrop> {
        return service.resolveDrop(pinCode).map { resp ->
            WearResolvedDrop(
                dropId = resp.dropId,
                fileName = resp.fileName,
                fileSize = resp.fileSize,
                appName = resp.appName,
                versionName = resp.versionName,
                downloadUrl = resp.downloadUrl,
            )
        }
    }

    suspend fun ackDrop(dropId: String): Result<Unit> = service.ackDrop(dropId)
}
