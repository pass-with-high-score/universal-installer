package app.pwhs.core.network

import io.ktor.client.request.HttpRequestBuilder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VirusDetecHttpHelperTest {

    @After
    fun tearDown() {
        VirusDetecHttpHelper.defaultAppFlavor = null
    }

    @Test
    fun attachCommonHeaders_includesDefaultAppFlavorWhenSet() = runBlocking {
        VirusDetecHttpHelper.defaultAppFlavor = "play"
        val helper = VirusDetecHttpHelper()
        val builder = HttpRequestBuilder()

        helper.attachCommonHeaders(builder)

        assertEquals("play", builder.headers[VirusDetecHttpHelper.HEADER_APP_FLAVOR])
    }

    @Test
    fun attachCommonHeaders_omitsAppFlavorWhenNullOrBlank() = runBlocking {
        VirusDetecHttpHelper.defaultAppFlavor = "   "
        val helper = VirusDetecHttpHelper()
        val builder = HttpRequestBuilder()

        helper.attachCommonHeaders(builder)

        assertNull(builder.headers[VirusDetecHttpHelper.HEADER_APP_FLAVOR])
    }

    @Test
    fun attachCommonHeaders_usesExplicitProviderAndTrimsValue() = runBlocking {
        VirusDetecHttpHelper.defaultAppFlavor = "play"
        val helper = VirusDetecHttpHelper(appFlavorProvider = { " opensource " })
        val builder = HttpRequestBuilder()

        helper.attachCommonHeaders(builder)

        assertEquals("opensource", builder.headers[VirusDetecHttpHelper.HEADER_APP_FLAVOR])
    }

    @Test
    fun attachCommonHeaders_supportsTvFlavorPrefix() = runBlocking {
        VirusDetecHttpHelper.defaultAppFlavor = "tv_play"
        val helper = VirusDetecHttpHelper()
        val builder = HttpRequestBuilder()

        helper.attachCommonHeaders(builder)

        assertEquals("tv_play", builder.headers[VirusDetecHttpHelper.HEADER_APP_FLAVOR])
    }
}
