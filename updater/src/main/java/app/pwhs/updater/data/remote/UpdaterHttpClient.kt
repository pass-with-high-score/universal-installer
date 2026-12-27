package app.pwhs.updater.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp-backed Ktor client for `:updater`.
 * OkHttp automatically honors Android system HTTP/VPN proxies and system TLS stores.
 */
fun createUpdaterHttpClient(
    requestTimeoutMs: Long = 30_000L,
): HttpClient = HttpClient(OkHttp) {
    followRedirects = true
    engine {
        config {
            connectTimeout(15, TimeUnit.SECONDS)
            readTimeout(requestTimeoutMs, TimeUnit.MILLISECONDS)
            writeTimeout(15, TimeUnit.SECONDS)
            retryOnConnectionFailure(true)
        }
    }
    install(HttpTimeout) {
        requestTimeoutMillis = requestTimeoutMs
        connectTimeoutMillis = 15_000L
        socketTimeoutMillis = requestTimeoutMs
    }
}
