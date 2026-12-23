package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Context
import app.pwhs.universalinstaller.domain.scanner.DexTrackerScanner
import org.json.JSONObject
import java.io.InputStream
import java.util.Locale

internal object InspectorRuleCatalog {

    internal data class NativeRule(
        val patternLower: String,
        val isWildcardPrefix: Boolean,
        val tag: LibraryTag,
    )

    internal data class ComponentRule(
        val prefixLower: String,
        val tag: LibraryTag,
    )

    internal data class ParsedRules(
        val nativeExact: Map<String, LibraryTag>,
        val nativeWildcards: List<NativeRule>,
        val componentRules: List<ComponentRule>,
    )

    @Volatile
    private var cachedRules: ParsedRules? = null

    private fun getOrLoad(context: Context): ParsedRules {
        cachedRules?.let { return it }
        return synchronized(this) {
            cachedRules ?: runCatching {
                context.assets.open("inspector_lib_rules.json").use { parseRulesJson(it) }
            }.getOrDefault(ParsedRules(emptyMap(), emptyList(), emptyList()))
                .also { cachedRules = it }
        }
    }

    internal fun parseRulesJson(stream: InputStream): ParsedRules {
        val text = stream.bufferedReader().use { it.readText() }
        val root = JSONObject(text)

        val nativeExact = HashMap<String, LibraryTag>()
        val nativeWildcards = mutableListOf<NativeRule>()
        val nativeArr = root.optJSONArray("native")
        if (nativeArr != null) {
            for (i in 0 until nativeArr.length()) {
                val obj = nativeArr.getJSONObject(i)
                val pattern = obj.optString("pattern").lowercase(Locale.US).trim()
                if (pattern.isEmpty()) continue
                val tag = LibraryTag(
                    name = obj.optString("name"),
                    category = obj.optString("category"),
                    description = obj.optString("desc"),
                    isTrackerOrAd = obj.optBoolean("isRisk", false),
                )
                val starIdx = pattern.indexOf('*')
                if (starIdx >= 0) {
                    nativeWildcards.add(
                        NativeRule(
                            patternLower = pattern.substring(0, starIdx),
                            isWildcardPrefix = true,
                            tag = tag,
                        )
                    )
                } else {
                    nativeExact[pattern] = tag
                }
            }
        }
        nativeWildcards.sortByDescending { it.patternLower.length }

        val componentRules = mutableListOf<ComponentRule>()
        val compArr = root.optJSONArray("components")
        if (compArr != null) {
            for (i in 0 until compArr.length()) {
                val obj = compArr.getJSONObject(i)
                val prefix = obj.optString("prefix").lowercase(Locale.US).trim()
                if (prefix.isEmpty()) continue
                val tag = LibraryTag(
                    name = obj.optString("name"),
                    category = obj.optString("category"),
                    description = obj.optString("desc"),
                    isTrackerOrAd = obj.optBoolean("isRisk", false),
                )
                componentRules.add(ComponentRule(prefixLower = prefix, tag = tag))
            }
        }
        componentRules.sortByDescending { it.prefixLower.length }

        return ParsedRules(
            nativeExact = nativeExact,
            nativeWildcards = nativeWildcards,
            componentRules = componentRules,
        )
    }

    internal fun matchNativeLib(rules: ParsedRules, fileName: String): LibraryTag? {
        val lower = fileName.lowercase(Locale.US)
        rules.nativeExact[lower]?.let { return it }
        return rules.nativeWildcards.firstOrNull { rule ->
            lower.startsWith(rule.patternLower)
        }?.tag
    }

    fun matchNativeLib(context: Context, fileName: String): LibraryTag? {
        return matchNativeLib(getOrLoad(context), fileName)
    }

    internal fun matchComponentRule(rules: ParsedRules, className: String): LibraryTag? {
        val lower = className.lowercase(Locale.US)
        return rules.componentRules.firstOrNull { lower.startsWith(it.prefixLower) }?.tag
    }

    fun matchComponent(context: Context, className: String): LibraryTag? {
        val tracker = runCatching { DexTrackerScanner.matchClassName(context, className) }.getOrNull()
        if (tracker != null) {
            return LibraryTag(
                name = tracker.name,
                category = tracker.categories.firstOrNull() ?: "Tracker",
                description = tracker.categories.joinToString(" · "),
                website = tracker.website,
                isTrackerOrAd = true,
            )
        }
        return matchComponentRule(getOrLoad(context), className)
    }
}
