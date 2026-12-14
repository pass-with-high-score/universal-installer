package app.pwhs.core.network.apkmirror

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ApkMirrorSubmissionRecord(
    val id: String,
    val appName: String,
    val packageName: String = "",
    val versionName: String = "",
    val md5s: List<String> = emptyList(),
    val submittedAtMs: Long = System.currentTimeMillis(),
    val status: String = STATUS_SUBMITTED,
    val link: String? = null,
    val statusNote: String? = null,
    val lastCheckedAtMs: Long = 0L,
) {
    companion object {
        const val STATUS_SUBMITTED = "submitted"
        const val STATUS_LIKELY_RECEIVED = "likely_received"
        const val STATUS_PUBLISHED = "published"
        const val STATUS_REJECTED = "rejected"
    }
}

/**
 * Local & Cloud-Sync-backed history of APKMirror submissions.
 * - Prevents duplicate spam while a previous submission is awaiting moderation.
 * - Powers the APKMirror Submissions tracking UI so users can refresh live moderation/publish status.
 */
object ApkMirrorSubmissionHistory {
    private const val MAX_MD5_ENTRIES = 500
    private const val MAX_RECORDS = 100

    fun observeRecords(context: Context): Flow<List<ApkMirrorSubmissionRecord>> =
        context.dataStore.data.map { prefs -> parseRecords(prefs) }

    suspend fun getRecords(context: Context): List<ApkMirrorSubmissionRecord> =
        runCatching { parseRecords(context.dataStore.data.first()) }.getOrDefault(emptyList())

    suspend fun exportRecordsJson(context: Context): String? {
        val records = getRecords(context)
        if (records.isEmpty()) return null
        return runCatching { encodeRecords(records) }.getOrNull()
    }

    suspend fun getSubmittedMd5s(context: Context): Set<String> {
        return runCatching {
            val prefs = context.dataStore.data.first()
            val legacy = prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_MD5_HISTORY]
                .orEmpty()
                .lineSequence()
                .map { it.trim().lowercase(Locale.US) }
                .filter { it.isNotEmpty() }
            val fromRecords = parseRecords(prefs)
                .flatMap { it.md5s }
                .map { it.trim().lowercase(Locale.US) }
                .filter { it.isNotEmpty() }
            (legacy + fromRecords).toSet()
        }.getOrDefault(emptySet())
    }

    suspend fun isAllSubmitted(context: Context, md5s: Collection<String>): Boolean {
        val normalized = md5s.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return false
        val history = getSubmittedMd5s(context)
        return normalized.all { it in history }
    }

    suspend fun recordSubmitted(
        context: Context,
        md5s: Collection<String>,
        appName: String = "",
        packageName: String = "",
        versionName: String = "",
        likelyReceivedOnTimeout: Boolean = false,
        link: String? = null,
    ) {
        val normalized = md5s.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }.distinct()
        if (normalized.isEmpty()) return
        runCatching {
            context.dataStore.edit { prefs ->
                val existingMd5s = prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_MD5_HISTORY]
                    .orEmpty()
                    .lineSequence()
                    .map { it.trim().lowercase(Locale.US) }
                    .filter { it.isNotEmpty() }
                    .toMutableList()
                val existingSet = existingMd5s.toHashSet()
                for (md5 in normalized) {
                    if (existingSet.add(md5)) existingMd5s.add(md5)
                }
                prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_MD5_HISTORY] =
                    existingMd5s.takeLast(MAX_MD5_ENTRIES).joinToString("\n")

                val records = parseRecords(prefs).toMutableList()
                val recordId = normalized.first()
                records.removeAll { it.id == recordId }
                val record = ApkMirrorSubmissionRecord(
                    id = recordId,
                    appName = appName.ifBlank { packageName.ifBlank { "APK" } },
                    packageName = packageName,
                    versionName = versionName,
                    md5s = normalized,
                    submittedAtMs = System.currentTimeMillis(),
                    status = if (likelyReceivedOnTimeout) {
                        ApkMirrorSubmissionRecord.STATUS_LIKELY_RECEIVED
                    } else {
                        ApkMirrorSubmissionRecord.STATUS_SUBMITTED
                    },
                    link = link?.takeIf { it.isNotBlank() },
                )
                records.add(0, record)
                prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_RECORDS] =
                    encodeRecords(records.take(MAX_RECORDS))
            }
        }
    }

    suspend fun updateRecordStatus(
        context: Context,
        recordId: String,
        status: String,
        link: String? = null,
        statusNote: String? = null,
    ) {
        runCatching {
            context.dataStore.edit { prefs ->
                val records = parseRecords(prefs).map { rec ->
                    if (rec.id == recordId) {
                        rec.copy(
                            status = status,
                            link = link?.takeIf { it.isNotBlank() } ?: rec.link,
                            statusNote = statusNote?.takeIf { it.isNotBlank() } ?: rec.statusNote,
                            lastCheckedAtMs = System.currentTimeMillis(),
                        )
                    } else rec
                }
                prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_RECORDS] =
                    encodeRecords(records.take(MAX_RECORDS))
            }
        }
    }

    /**
     * Merges restored Cloud Sync records with existing local records without losing entries.
     */
    suspend fun mergeRecordsJson(context: Context, incomingJson: String?) {
        if (incomingJson.isNullOrBlank()) return
        val incoming = decodeRecords(incomingJson)
        if (incoming.isEmpty()) return

        runCatching {
            context.dataStore.edit { prefs ->
                val mergedById = linkedMapOf<String, ApkMirrorSubmissionRecord>()
                for (rec in parseRecords(prefs)) {
                    mergedById[rec.id] = rec
                }
                for (rec in incoming) {
                    val existing = mergedById[rec.id]
                    if (existing == null || rec.lastCheckedAtMs > existing.lastCheckedAtMs) {
                        mergedById[rec.id] = rec
                    }
                }
                val sorted = mergedById.values
                    .sortedByDescending { it.submittedAtMs }
                    .take(MAX_RECORDS)
                prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_RECORDS] = encodeRecords(sorted)

                val allMd5s = sorted.flatMap { it.md5s }
                    .map { it.trim().lowercase(Locale.US) }
                    .filter { it.isNotEmpty() }
                    .distinct()
                if (allMd5s.isNotEmpty()) {
                    val existingMd5s = prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_MD5_HISTORY]
                        .orEmpty()
                        .lineSequence()
                        .map { it.trim().lowercase(Locale.US) }
                        .filter { it.isNotEmpty() }
                        .toMutableList()
                    val set = existingMd5s.toHashSet()
                    for (m in allMd5s) {
                        if (set.add(m)) existingMd5s.add(m)
                    }
                    prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_MD5_HISTORY] =
                        existingMd5s.takeLast(MAX_MD5_ENTRIES).joinToString("\n")
                }
            }
        }
    }

    private fun parseRecords(prefs: Preferences): List<ApkMirrorSubmissionRecord> {
        val raw = prefs[SharedPrefsKeys.APKMIRROR_SUBMITTED_RECORDS].orEmpty()
        if (raw.isBlank()) return emptyList()
        return decodeRecords(raw)
    }

    private fun encodeRecords(records: List<ApkMirrorSubmissionRecord>): String {
        val arr = JSONArray()
        for (r in records) {
            val obj = JSONObject().apply {
                put("id", r.id)
                put("appName", r.appName)
                put("packageName", r.packageName)
                put("versionName", r.versionName)
                put("md5s", JSONArray(r.md5s))
                put("submittedAtMs", r.submittedAtMs)
                put("status", r.status)
                if (!r.link.isNullOrBlank()) put("link", r.link)
                if (!r.statusNote.isNullOrBlank()) put("statusNote", r.statusNote)
                put("lastCheckedAtMs", r.lastCheckedAtMs)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeRecords(raw: String): List<ApkMirrorSubmissionRecord> = runCatching {
        val arr = JSONArray(raw)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isEmpty()) continue
                val md5Arr = obj.optJSONArray("md5s")
                val md5s = buildList {
                    if (md5Arr != null) {
                        for (j in 0 until md5Arr.length()) {
                            val m = md5Arr.optString(j).trim().lowercase(Locale.US)
                            if (m.isNotEmpty()) add(m)
                        }
                    }
                }
                add(
                    ApkMirrorSubmissionRecord(
                        id = id,
                        appName = obj.optString("appName").ifBlank { "APK" },
                        packageName = obj.optString("packageName"),
                        versionName = obj.optString("versionName"),
                        md5s = md5s,
                        submittedAtMs = obj.optLong("submittedAtMs", 0L),
                        status = obj.optString("status").ifBlank { ApkMirrorSubmissionRecord.STATUS_SUBMITTED },
                        link = obj.optString("link").takeIf { it.isNotBlank() && it != "null" },
                        statusNote = obj.optString("statusNote").takeIf { it.isNotBlank() && it != "null" },
                        lastCheckedAtMs = obj.optLong("lastCheckedAtMs", 0L),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
