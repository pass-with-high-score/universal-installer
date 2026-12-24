package app.pwhs.updater.domain.matcher

import app.pwhs.updater.domain.model.AssetArtifact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartAbiMatcherTest {

    private val tvRegex = "^tv-.*\\.apk$"

    @Test
    fun `selectBestAsset picks TV APK when regex matches`() {
        val assets = listOf(
            AssetArtifact(name = "app-play-release.aab", downloadUrl = "https://example.com/app.aab"),
            AssetArtifact(name = "app-release.apk", downloadUrl = "https://example.com/app.apk"),
            AssetArtifact(name = "tv-play-release.aab", downloadUrl = "https://example.com/tv.aab"),
            AssetArtifact(name = "tv-release.apk", downloadUrl = "https://example.com/tv.apk"),
            AssetArtifact(name = "wearos-release.apk", downloadUrl = "https://example.com/wear.apk"),
        )

        val selected = SmartAbiMatcher.selectBestAsset(
            assets = assets,
            deviceAbis = listOf("arm64-v8a"),
            customFilterRegex = tvRegex,
        )

        assertEquals("tv-release.apk", selected?.name)
    }

    @Test
    fun `selectBestAsset returns null when regex matches no asset`() {
        val assets = listOf(
            AssetArtifact(name = "app-play-release.aab", downloadUrl = "https://example.com/app.aab"),
            AssetArtifact(name = "app-release.apk", downloadUrl = "https://example.com/app.apk"),
            AssetArtifact(name = "wearos-release.apk", downloadUrl = "https://example.com/wear.apk"),
        )

        val selected = SmartAbiMatcher.selectBestAsset(
            assets = assets,
            deviceAbis = listOf("arm64-v8a"),
            customFilterRegex = tvRegex,
        )

        assertNull(selected)
    }
}
