package app.pwhs.core.network

import app.pwhs.core.domain.model.CommunityFlags
import app.pwhs.core.domain.model.CommunityTrust
import app.pwhs.core.domain.model.CommunityTrustProDetails
import app.pwhs.core.domain.model.Finding
import app.pwhs.core.domain.model.LookupResponse
import app.pwhs.core.domain.model.ScanHistoryItem
import app.pwhs.core.domain.model.ScanHistoryPage
import app.pwhs.core.domain.model.ScanReport
import app.pwhs.core.domain.model.ScanStepUpdate
import app.pwhs.core.domain.model.SeverityLevel
import app.pwhs.core.domain.model.SignatureIntel
import app.pwhs.core.domain.model.SignatureStatus
import app.pwhs.core.domain.model.Verdict
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

/**
 * Safe helper that avoids `org.json.JSONObject.optString` returning the literal `"null"`
 * when a JSON field is explicitly `null`.
 */
internal fun JSONObject.optNullableString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val raw = opt(key) ?: return null
    val str = raw.toString().trim()
    return str.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
}

internal fun JSONObject.optSafeString(key: String, default: String = ""): String =
    optNullableString(key) ?: default

internal fun JSONObject.optStringList(key: String): List<String> {
    val arr = optJSONArray(key) ?: return emptyList()
    return buildList {
        for (i in 0 until arr.length()) {
            if (!arr.isNull(i)) {
                val value = arr.optString(i).trim()
                if (value.isNotBlank() && !value.equals("null", ignoreCase = true)) {
                    add(value)
                }
            }
        }
    }
}

/**
 * Defensive JSON parsers for VirusDetec / AppShield core responses.
 * All fields use safe `opt*` defaults so partial or evolving backend responses never crash.
 */
object VirusDetecJsonParser {

    fun parseTrialStatusResponse(json: JSONObject): TrialStatusResponse {
        val milestones = json.optStringList("claimed_milestones").toSet()
        return TrialStatusResponse(
            granted = json.optBoolean("granted", false),
            newUserTrialClaimed = json.optBoolean("new_user_trial_claimed", false),
            claimedMilestones = milestones,
            trialExpiresAt = json.optLong("trial_expires_at", 0L),
            serverTime = json.optLong("server_time", 0L),
            isTrialActive = json.optBoolean("is_trial_active", false),
        )
    }

    fun parseSignatureIntel(json: JSONObject): SignatureIntel {
        return SignatureIntel(
            status = SignatureStatus.fromString(json.optNullableString("status")),
            developerLabel = json.optSafeString("developer_label"),
            isCriticalProtected = json.optBoolean("is_critical_protected", false),
            officialCertPrefixes = json.optStringList("official_cert_prefixes"),
        )
    }

    fun parseCommunityTrust(json: JSONObject): CommunityTrust {
        val proDetailsObj = json.optJSONObject("pro_details")
        val proDetails = proDetailsObj?.let { details ->
            val flagsObj = details.optJSONObject("flags")
            val flags = if (flagsObj != null) {
                CommunityFlags(
                    hiddenAds = flagsObj.optInt("hidden_ads", 0),
                    fakeMod = flagsObj.optInt("fake_mod", 0),
                    crash = flagsObj.optInt("crash", 0),
                    malware = flagsObj.optInt("malware", 0),
                )
            } else {
                CommunityFlags()
            }
            CommunityTrustProDetails(
                installFailCount = details.optInt("install_fail_count", 0),
                safeVotes = details.optInt("safe_votes", 0),
                flags = flags,
            )
        }
        return CommunityTrust(
            trustScore = json.optInt("trust_score", 50),
            verdictBadge = json.optSafeString("verdict_badge"),
            installSuccessCount = json.optInt("install_success_count", 0),
            totalFlagsCount = json.optInt("total_flags_count", 0),
            proDetails = proDetails,
        )
    }

    fun parseLookupResponse(json: JSONObject): LookupResponse {
        val cached = json.optBoolean("cached", false)
        val needUpload = json.optBoolean("need_upload", false)
        val shareUrl = json.optNullableString("share_url")
        val signatureIntel = json.optJSONObject("signature_intel")?.let(::parseSignatureIntel)
        val communityTrust = json.optJSONObject("community_trust")?.let(::parseCommunityTrust)

        val report = json.optJSONObject("report")?.let { reportJson ->
            val parsed = parseScanReport(reportJson)
            parsed.copy(
                shareUrl = parsed.shareUrl ?: shareUrl,
                signatureIntel = parsed.signatureIntel ?: signatureIntel,
                communityTrust = parsed.communityTrust ?: communityTrust,
            )
        }
        val precheckReport = json.optJSONObject("precheck_report")?.let { precheckJson ->
            val parsed = parseScanReport(precheckJson)
            parsed.copy(
                shareUrl = parsed.shareUrl ?: shareUrl,
                signatureIntel = parsed.signatureIntel ?: signatureIntel,
                communityTrust = parsed.communityTrust ?: communityTrust,
            )
        }

        return LookupResponse(
            cached = cached,
            needUpload = needUpload,
            report = report,
            precheckReport = precheckReport,
            shareUrl = shareUrl,
            signatureIntel = signatureIntel,
            communityTrust = communityTrust,
        )
    }

    fun parseScanStepUpdate(json: JSONObject): ScanStepUpdate {
        return ScanStepUpdate(
            jobId = json.optSafeString("job_id"),
            status = json.optSafeString("status"),
            stepCode = json.optSafeString("step_code"),
            progressPercent = json.optInt("progress_percent", 0),
            message = json.optSafeString("message"),
            errorCode = json.optNullableString("error_code"),
            report = json.optJSONObject("report")?.let(::parseScanReport),
        )
    }

    fun parseSseLine(line: String): ScanStepUpdate? {
        if (!line.startsWith("data:")) return null
        val dataContent = line.removePrefix("data:").trim()
        if (dataContent.isEmpty() || dataContent == "{}") return null
        return runCatching {
            parseScanStepUpdate(JSONObject(dataContent))
        }.onFailure {
            Timber.w(it, "Failed to parse SSE line: $dataContent")
        }.getOrNull()
    }

    fun parseScanReport(json: JSONObject): ScanReport {
        val findingsArray = json.optJSONArray("findings") ?: JSONArray()
        val findings = mutableListOf<Finding>()
        for (i in 0 until findingsArray.length()) {
            val f = findingsArray.optJSONObject(i) ?: continue
            findings.add(
                Finding(
                    scanner = f.optSafeString("scanner"),
                    ruleId = f.optSafeString("rule_id"),
                    severity = SeverityLevel.fromString(f.optNullableString("severity")),
                    scoreImpact = f.optInt("score_impact", 0),
                    title = f.optSafeString("title"),
                    description = f.optSafeString("description"),
                    evidence = f.optNullableString("evidence"),
                )
            )
        }

        val dexHashes = json.optStringList("dex_hashes")

        return ScanReport(
            sha256 = json.optSafeString("sha256"),
            dexHashes = dexHashes,
            packageName = json.optSafeString("package_name"),
            appName = json.optSafeString("app_name"),
            versionName = json.optSafeString("version_name"),
            versionCode = json.optLong("version_code", 0),
            certSha256 = json.optSafeString("cert_sha256"),
            verdict = Verdict.fromString(json.optNullableString("verdict")),
            riskScore = json.optInt("risk_score", 0),
            findings = findings,
            scannerVersion = json.optSafeString("scanner_version", "1.2.1"),
            createdAt = json.optSafeString("created_at"),
            updatedAt = json.optSafeString("updated_at"),
            shareUrl = json.optNullableString("share_url"),
            signatureIntel = json.optJSONObject("signature_intel")?.let(::parseSignatureIntel),
            communityTrust = json.optJSONObject("community_trust")?.let(::parseCommunityTrust),
        )
    }

    fun parseScanHistoryItem(json: JSONObject): ScanHistoryItem {
        val rawSigStatus = json.optNullableString("signature_status")
            ?: json.optJSONObject("signature_intel")?.optNullableString("status")
        return ScanHistoryItem(
            sha256 = json.optSafeString("sha256"),
            packageName = json.optSafeString("package_name"),
            appName = json.optSafeString("app_name"),
            versionName = json.optSafeString("version_name"),
            versionCode = json.optLong("version_code", 0L),
            verdict = Verdict.fromString(json.optNullableString("verdict")),
            riskScore = json.optInt("risk_score", 0),
            signatureStatus = SignatureStatus.fromString(rawSigStatus),
            deviceLabel = json.optSafeString("device_label"),
            scannedAt = json.optSafeString("scanned_at"),
        )
    }

    fun parseScanHistoryPage(json: JSONObject): ScanHistoryPage {
        val arr = json.optJSONArray("items") ?: JSONArray()
        val items = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(parseScanHistoryItem(obj))
            }
        }
        return ScanHistoryPage(
            items = items,
            nextCursor = json.optNullableString("next_cursor"),
        )
    }
}
