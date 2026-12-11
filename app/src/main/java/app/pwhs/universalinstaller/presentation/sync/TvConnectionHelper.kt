package app.pwhs.universalinstaller.presentation.sync

import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

internal object TvConnectionHelper {

    data class ConnectResult(
        val targetUrl: String,
        val savedIp: String,
    )

    suspend fun probeTvTarget(
        resolvedIp: String,
        host: String,
        port: Int,
    ): ConnectResult? = withContext(Dispatchers.IO) {
        val candidatePorts = if (resolvedIp.contains(":")) {
            listOf(port) + listOf(8787, 8788, 8789, 8790, 8791, 8792).filter { it != port }
        } else {
            listOf(8787, 8788, 8789, 8790, 8791, 8792)
        }
        for (p in candidatePorts) {
            val pingUrl = "http://$host:$p/ping?connect=1"
            val ok = runCatching {
                val conn = URL(pingUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 2500
                conn.readTimeout = 2500
                conn.setRequestProperty("User-Agent", "${Build.MANUFACTURER} ${Build.MODEL} (Universal Installer App)")
                val code = conn.responseCode
                val body = if (code == 200) conn.inputStream.bufferedReader().use { it.readText().trim() } else ""
                conn.disconnect()
                code == 200 && (body == "pong" || body.isEmpty())
            }.getOrDefault(false)
            if (ok) {
                val saved = if (resolvedIp.contains(":")) resolvedIp else "$host:$p"
                return@withContext ConnectResult("http://$host:$p/", saved)
            }
        }
        null
    }

    suspend fun isRemoteDisconnected(pingUrl: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL(pingUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 3000
            conn.readTimeout = 3000
            conn.setRequestProperty("User-Agent", "${Build.MANUFACTURER} ${Build.MODEL} (Universal Installer App)")
            val code = conn.responseCode
            if (code == 200) conn.inputStream.use { it.readBytes() }
            conn.disconnect()
            code == HttpURLConnection.HTTP_GONE
        }.getOrDefault(false)
    }

    suspend fun notifyDisconnect(targetUrl: String) = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(targetUrl)
            val host = parsed.host ?: return@runCatching
            val port = parsed.port.takeIf { it > 0 } ?: 8787
            val conn = URL("http://$host:$port/disconnect").openConnection() as HttpURLConnection
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            conn.responseCode
            conn.disconnect()
        }
    }
}
