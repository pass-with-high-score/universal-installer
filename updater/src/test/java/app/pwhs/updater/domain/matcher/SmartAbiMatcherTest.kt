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

    @Test
    fun `inferVariantRegex remembers ABI variant across versions`() {
        val currentAssets = listOf(
            AssetArtifact(name = "app-v2.1.0-arm64-v8a.apk", downloadUrl = "https://example.com/arm64.apk"),
            AssetArtifact(name = "app-v2.1.0-armeabi-v7a.apk", downloadUrl = "https://example.com/armv7.apk"),
            AssetArtifact(name = "app-v2.1.0-x86_64.apk", downloadUrl = "https://example.com/x64.apk"),
        )
        val regex = SmartAbiMatcher.inferVariantRegex("app-v2.1.0-arm64-v8a.apk", currentAssets)
        val nextReleaseAssets = listOf(
            AssetArtifact(name = "app-v2.2.0-arm64-v8a.apk", downloadUrl = "https://example.com/next-arm64.apk"),
            AssetArtifact(name = "app-v2.2.0-armeabi-v7a.apk", downloadUrl = "https://example.com/next-armv7.apk"),
        )

        val picked = SmartAbiMatcher.selectBestAsset(
            assets = nextReleaseAssets,
            deviceAbis = listOf("armeabi-v7a"),
            customFilterRegex = regex,
        )

        assertEquals("app-v2.2.0-arm64-v8a.apk", picked?.name)
    }

    @Test
    fun `inferVariantRegex remembers flavor variant across versions`() {
        val currentAssets = listOf(
            AssetArtifact(name = "app-1.0.0-foss.apk", downloadUrl = "https://example.com/foss.apk"),
            AssetArtifact(name = "app-1.0.0-gms.apk", downloadUrl = "https://example.com/gms.apk"),
        )
        val regex = SmartAbiMatcher.inferVariantRegex("app-1.0.0-foss.apk", currentAssets)
        val nextReleaseAssets = listOf(
            AssetArtifact(name = "app-2.0.0-gms.apk", downloadUrl = "https://example.com/next-gms.apk"),
            AssetArtifact(name = "app-2.0.0-foss.apk", downloadUrl = "https://example.com/next-foss.apk"),
        )

        val picked = SmartAbiMatcher.selectBestAsset(
            assets = nextReleaseAssets,
            deviceAbis = listOf("arm64-v8a"),
            customFilterRegex = regex,
        )

        assertEquals("app-2.0.0-foss.apk", picked?.name)
    }
}
