package app.pwhs.core.network.intel

import android.os.Build
import app.pwhs.core.network.optNullableString
import app.pwhs.core.network.optSafeString
import app.pwhs.core.network.optStringList
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

enum class DoctorAction {
    NONE,
    OPEN_DEVELOPER_OPTIONS,
    OPEN_PLAY_PROTECT_SETTINGS,
    ENABLE_SHIZUKU_BYPASS_LOW_TARGET_SDK,
    RETRY_WITH_DOWNGRADE_FLAG,
    UNINSTALL_KEEP_DATA_AND_RETRY,
    SWITCH_TO_DEFAULT_INSTALLER,
    STRIP_INCOMPATIBLE_ABI_SPLITS;

    companion object {
        fun fromString(value: String?): DoctorAction {
            val normalized = value?.trim()?.uppercase() ?: return NONE
            return entries.firstOrNull { it.name == normalized } ?: NONE
        }
    }
}

data class ProRemediation(
    val recommendedAction: DoctorAction = DoctorAction.NONE,
    val steps: List<String> = emptyList(),
)

data class DiagnoseRequest(
    val errorCode: String,
    val rawMessage: String = "",
    val manufacturer: String = Build.MANUFACTURER ?: "",
    val brand: String = Build.BRAND ?: "",
    val romFamily: String = "ANY",
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val installerMode: String = "DEFAULT",
    val isUpdate: Boolean = false,
    val certMismatch: Boolean = false,
)

data class DiagnoseResponse(
    val errorCode: String = "",
    val title: String = "",
    val plainExplanation: String = "",
    val communityOccurrencePct: Int = 0,
    val proRemediation: ProRemediation? = null,
)

data class RadarCheckItem(
    val packageName: String,
    val versionCode: Long,
    val certSha256: String = "",
)

data class RadarUpdateItem(
    val packageName: String,
    val currentVersionCode: Long = 0L,
    val latestVersionCode: Long = 0L,
    val latestVersionName: String = "",
    val certMatchesInstalled: Boolean = false,
    val verifiedOfficial: Boolean = false,
    val hasUnofficialNewerMod: Boolean = false,
    val seenDevicesCount: Int = 0,
    val updatedAt: String = "",
)

object DoctorRadarJsonParser {
    fun parseDiagnoseResponse(json: JSONObject): DiagnoseResponse {
        val rawPct = json.optDouble("community_occurrence_pct", 0.0)
        val occurrencePct = if (rawPct.isNaN() || rawPct.isInfinite()) 0 else rawPct.roundToInt().coerceIn(0, 100)
        val remediationObj = json.optJSONObject("pro_remediation")
        val remediation = remediationObj?.let { rem ->
            val actionStr = rem.optNullableString("recommended_action")
                ?: rem.optNullableString("action")
            ProRemediation(
                recommendedAction = DoctorAction.fromString(actionStr),
                steps = rem.optStringList("steps"),
            )
        }
        return DiagnoseResponse(
            errorCode = json.optSafeString("error_code"),
            title = json.optSafeString("title"),
            plainExplanation = json.optSafeString("plain_explanation"),
            communityOccurrencePct = occurrencePct,
            proRemediation = remediation,
        )
    }

    fun parseRadarUpdateItem(json: JSONObject): RadarUpdateItem {
        return RadarUpdateItem(
            packageName = json.optSafeString("package_name"),
            currentVersionCode = json.optLong("current_version_code", 0L),
            latestVersionCode = json.optLong("latest_version_code", 0L),
            latestVersionName = json.optSafeString("latest_version_name"),
            certMatchesInstalled = json.optBoolean("cert_matches_installed", false),
            verifiedOfficial = json.optBoolean("verified_official", false),
            hasUnofficialNewerMod = json.optBoolean("has_unofficial_newer_mod", false),
            seenDevicesCount = json.optInt("seen_devices_count", 0),
            updatedAt = json.optSafeString("updated_at"),
        )
    }

    fun parseRadarCheckBody(rawBody: String): List<RadarUpdateItem> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            obj.optJSONArray("updates") ?: obj.optJSONArray("items") ?: JSONArray()
        }
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val parsed = parseRadarUpdateItem(item)
                if (parsed.packageName.isNotBlank()) {
                    add(parsed)
                }
            }
        }
    }
}
