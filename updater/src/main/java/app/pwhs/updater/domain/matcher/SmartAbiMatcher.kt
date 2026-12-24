package app.pwhs.updater.domain.matcher

import android.os.Build
import app.pwhs.updater.domain.model.AssetArtifact

/**
 * Matches and selects the most optimal APK asset for the current device's CPU architecture.
 *
 * Employs architecture alias mapping (e.g. arm64-v8a <-> aarch64 / arm64) inspired by Obtainium
 * and falls back gracefully to universal APKs when specific architecture builds are absent.
 */
object SmartAbiMatcher {

    val PACKAGE_EXTENSIONS = setOf(".apk", ".apks", ".xapk", ".apkm")

    fun isPackageAsset(name: String): Boolean =
        PACKAGE_EXTENSIONS.any { ext -> name.endsWith(ext, ignoreCase = true) }

    private val ABI_ALIASES = mapOf(
        "arm64-v8a" to listOf("arm64-v8a", "arm64", "aarch64"),
        "armeabi-v7a" to listOf("armeabi-v7a", "armv7", "armeabi", "arm7"),
        "x86_64" to listOf("x86_64", "x64"),
        "x86" to listOf("x86"),
    )

    private val UNIVERSAL_TOKENS = listOf("universal", "all", "fat", "full")

    /**
     * Detects an architecture tag from the asset filename (e.g. "arm64-v8a", "armeabi-v7a", "x86_64", "x86", "universal").
     */
    fun detectAbiTag(name: String): String? {
        val lower = name.lowercase()
        for ((canonical, aliases) in ABI_ALIASES) {
            if (aliases.any { lower.contains(it) }) {
                return canonical
            }
        }
        if (UNIVERSAL_TOKENS.any { lower.contains(it) }) {
            return "universal"
        }
        return null
    }

    /**
     * Selects the best asset from [assets] for the given [deviceAbis].
     */
    fun selectBestAsset(
        assets: List<AssetArtifact>,
        deviceAbis: List<String> = Build.SUPPORTED_ABIS.toList(),
        customFilterRegex: String? = null,
    ): AssetArtifact? {
        if (assets.isEmpty()) return null

        var packageAssets = assets.filter { asset ->
            PACKAGE_EXTENSIONS.any { ext -> asset.name.endsWith(ext, ignoreCase = true) }
        }
        if (packageAssets.isEmpty()) return null

        // Apply custom user regex if present — return null if no asset matches so form-factor
        // filters (e.g. TV/Wear builds) never fall back to an incompatible package.
        if (!customFilterRegex.isNullOrBlank()) {
            val regex = runCatching { Regex(customFilterRegex, RegexOption.IGNORE_CASE) }.getOrNull()
            if (regex != null) {
                val filtered = packageAssets.filter { regex.containsMatchIn(it.name) }
                if (filtered.isEmpty()) return null
                packageAssets = filtered
            }
        }

        if (packageAssets.size == 1) return packageAssets.first()

        // 1. Try matching against device ABIs in order of priority
        for (abi in deviceAbis) {
            val aliases = ABI_ALIASES[abi] ?: listOf(abi)
            val matched = packageAssets.filter { asset ->
                val nameLower = asset.name.lowercase()
                aliases.any { alias ->
                    nameLower.contains(alias.lowercase())
                }
            }
            if (matched.isNotEmpty()) {
                // If single match found, return it; otherwise prefer standard apk
                return matched.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) } ?: matched.first()
            }
        }

        // 2. Try universal / all fallback
        val universalAsset = packageAssets.firstOrNull { asset ->
            val nameLower = asset.name.lowercase()
            UNIVERSAL_TOKENS.any { token -> nameLower.contains(token) }
        }
        if (universalAsset != null) return universalAsset

        // 3. Fallback to the first apk
        return packageAssets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) } ?: packageAssets.first()
    }

    private val VERSION_TOKEN_REGEX = Regex(
        """v?\d+(?:\.\d+)+(?:[-._]?(?:alpha|beta|rc|pre|dev|nightly|snapshot|r)\d*)?|\b\d{4,}\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Infers a version-agnostic regex identifying [chosenAssetName] among [allAssets] so
     * future releases auto-select the same variant without prompting again (issue #220).
     * Returns null when the inferred pattern does not uniquely match [chosenAssetName].
     */
    fun inferVariantRegex(
        chosenAssetName: String,
        allAssets: List<AssetArtifact>,
    ): String? {
        val packageAssets = allAssets.filter { isPackageAsset(it.name) }
        if (packageAssets.size <= 1) return null

        val marker = "__VER_WILDCARD__"
        val replaced = VERSION_TOKEN_REGEX.replace(chosenAssetName, marker)
        val escaped = replaced
            .split(marker)
            .joinToString(".*") { Regex.escape(it) }
            .replace(Regex("""(\.\*){2,}"""), ".*")
        val pattern = "^$escaped$"
        val compiled = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull() ?: return null
        if (!compiled.containsMatchIn(chosenAssetName)) return null
        return if (packageAssets.count { compiled.containsMatchIn(it.name) } == 1) pattern else null
    }
}
