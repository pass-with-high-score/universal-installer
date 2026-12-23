package app.pwhs.universalinstaller.presentation.manage

import app.pwhs.universalinstaller.presentation.install.controller.ShizukuShellExecutor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuBatchScriptTest {

    @Test
    fun buildBatchComponentScript_disable_singleQuotesTargetsAndInnerClasses() {
        val script = ShizukuShellExecutor.buildBatchComponentScript(
            packageName = "com.example.game",
            componentNames = listOf(
                "com.ads.BannerActivity",
                "com.ads.Sdk\$InnerActivity",
            ),
            enabled = false,
        )
        assertTrue(script.contains("'com.example.game/com.ads.BannerActivity'"))
        assertTrue(script.contains("'com.example.game/com.ads.Sdk\$InnerActivity'"))
        assertTrue(script.contains("pm disable --user 0"))
        assertTrue(script.contains("pm disable-user --user 0"))
        assertTrue(script.contains("new state: disabled"))
    }

    @Test
    fun buildBatchComponentScript_enable_usesPmEnableOnly() {
        val script = ShizukuShellExecutor.buildBatchComponentScript(
            packageName = "com.example.game",
            componentNames = listOf("com.ads.Sdk\$InnerActivity"),
            enabled = true,
        )
        assertTrue(script.contains("'com.example.game/com.ads.Sdk\$InnerActivity'"))
        assertTrue(script.contains("pm enable --user 0"))
        assertTrue(script.contains("new state: enabled"))
        assertTrue(!script.contains("pm disable"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun buildBatchComponentScript_rejectsMaliciousPackageName() {
        ShizukuShellExecutor.buildBatchComponentScript(
            packageName = "com.example;rm -rf /",
            componentNames = listOf("com.example.A"),
            enabled = false,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun buildBatchComponentScript_rejectsMaliciousComponentName() {
        ShizukuShellExecutor.buildBatchComponentScript(
            packageName = "com.example.game",
            componentNames = listOf("com.example.A'$(id)"),
            enabled = false,
        )
    }

    @Test
    fun parseBatchComponentOutput_tracksSucceededAndMissingAsFailed() {
        val pkg = "com.example.game"
        val requested = listOf(
            "com.ads.One",
            "com.ads.Two\$Inner",
            "com.ads.Three",
        )
        val stdout = """
            OK:com.example.game/com.ads.One
            ERR:com.example.game/com.ads.Two${'$'}Inner
            some unrelated warning line
        """.trimIndent()
        val parsed = ShizukuShellExecutor.parseBatchComponentOutput(pkg, requested, stdout)
        assertEquals(setOf("com.ads.One"), parsed.succeeded)
        assertEquals(setOf("com.ads.Two\$Inner", "com.ads.Three"), parsed.failed)
    }
}
