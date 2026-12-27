package app.pwhs.updater.domain

import app.pwhs.updater.domain.provider.GitHubReleaseProvider
import app.pwhs.updater.domain.usecase.AddTrackedAppUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseProviderTest {

    @Test
    fun extractRepoPath_validUrls_extractsCorrectly() {
        assertEquals(
            "JunkFood02/Seal",
            GitHubReleaseProvider.extractRepoPath("https://github.com/JunkFood02/Seal"),
        )
        assertEquals(
            "JunkFood02/Seal",
            GitHubReleaseProvider.extractRepoPath("https://github.com/JunkFood02/Seal/releases/tag/v1.12.0"),
        )
        assertEquals(
            "revanced/revanced-manager",
            GitHubReleaseProvider.extractRepoPath("github.com/revanced/revanced-manager.git"),
        )
        assertEquals(
            "pass-with-high-score/universal-installer",
            GitHubReleaseProvider.extractRepoPath("https://github.com/pass-with-high-score/universal-installer/releases/"),
        )
        assertEquals(
            "owner/repo",
            GitHubReleaseProvider.extractRepoPath("HTTPS://WWW.GITHUB.COM/owner/repo?tab=readme"),
        )
        assertEquals(
            "owner/repo",
            GitHubReleaseProvider.extractRepoPath("https://api.github.com/repos/owner/repo/releases"),
        )
    }

    @Test
    fun parseExpandedAssetsHtml_extractsPackageDownloadLinks() {
        val html = """
            <ul>
              <li><a href="/pass-with-high-score/universal-installer/releases/download/v2.3.2/app-opensource-release.apk">app</a></li>
              <li><a href="/pass-with-high-score/universal-installer/releases/download/v2.3.2/app-opensource-release.apk">dup</a></li>
              <li><a href="/other/repo/releases/download/v1.0/other.apk">other</a></li>
            </ul>
        """.trimIndent()
        val assets = GitHubReleaseProvider.parseExpandedAssetsHtml(html, "pass-with-high-score/universal-installer")
        assertEquals(1, assets.size)
        assertEquals("app-opensource-release.apk", assets.first().name)
        assertEquals(
            "https://github.com/pass-with-high-score/universal-installer/releases/download/v2.3.2/app-opensource-release.apk",
            assets.first().downloadUrl,
        )
    }

    @Test
    fun extractRepoDisplaySlug_releasesUrl_returnsRepoName() {
        assertEquals(
            "universal-installer",
            AddTrackedAppUseCase.extractRepoDisplaySlug("https://github.com/pass-with-high-score/universal-installer/releases"),
        )
    }

    @Test
    fun extractCleanVersion_variousTags_cleansPrefixes() {
        assertEquals("1.12.0", GitHubReleaseProvider.extractCleanVersion("v1.12.0"))
        assertEquals("2.0.1", GitHubReleaseProvider.extractCleanVersion("release-2.0.1"))
        assertEquals("0.9.4", GitHubReleaseProvider.extractCleanVersion("app-0.9.4"))
        assertEquals("1.0", GitHubReleaseProvider.extractCleanVersion("1.0"))
    }

    @Test
    fun canHandle_githubUrls_returnsTrue() {
        val provider = GitHubReleaseProvider()
        assertTrue(provider.canHandle("https://github.com/vfsfitvnm/ViMusic"))
        assertFalse(provider.canHandle("https://gitlab.com/fdroid/fdroidclient"))
    }
}
