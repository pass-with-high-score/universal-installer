package app.pwhs.universalinstaller.presentation.install.util

object VersionDisplayFormatter {
    fun format(
        versionName: String?,
        versionCode: Long?,
        prefixV: Boolean = false,
        fallbackWhenBlank: String = "",
    ): String {
        val rawName = versionName?.trim().orEmpty()
        val displayName = when {
            rawName.isNotEmpty() ->
                if (prefixV && !rawName.startsWith("v", ignoreCase = true)) "v$rawName" else rawName
            fallbackWhenBlank.isNotEmpty() -> fallbackWhenBlank
            else -> ""
        }
        val code = versionCode?.takeIf { it > 0L }
        return when {
            displayName.isNotEmpty() && code != null ->
                if (displayName.endsWith("($code)")) displayName else "$displayName ($code)"
            displayName.isNotEmpty() -> displayName
            code != null -> "($code)"
            else -> ""
        }
    }
}
