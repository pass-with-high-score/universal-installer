package app.pwhs.universalinstaller.presentation.sync.quickdrop

import android.content.Context
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight DataStore-backed persistence for Quick Drop upload history so users can
 * leave and return to Quick Drop without losing active PIN codes or recent drop records.
 */
internal object QuickDropHistoryStore {
    private const val MAX_ITEMS = 20

    suspend fun load(context: Context, nowMs: Long = System.currentTimeMillis()): List<QuickDropHistoryItem> {
        val raw = runCatching {
            context.dataStore.data.first()[PreferencesKeys.QUICK_DROP_HISTORY]
        }.getOrNull().orEmpty()
        return parseJson(raw, nowMs)
    }

    suspend fun record(
        context: Context,
        item: QuickDropHistoryItem,
        nowMs: Long = System.currentTimeMillis(),
    ): List<QuickDropHistoryItem> {
        val current = load(context, nowMs).filterNot { it.dropId == item.dropId }
        val updated = (listOf(item) + current).take(MAX_ITEMS)
        save(context, updated)
        return updated
    }

    suspend fun remove(
        context: Context,
        dropId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<QuickDropHistoryItem> {
        val updated = load(context, nowMs).filterNot { it.dropId == dropId }
        save(context, updated)
        return updated
    }

    suspend fun clearExpired(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ): List<QuickDropHistoryItem> {
        val updated = load(context, nowMs).filter { it.expiresAtEpochMs > nowMs }
        save(context, updated)
        return updated
    }

    private suspend fun save(context: Context, items: List<QuickDropHistoryItem>) {
        val serialized = serializeJson(items)
        runCatching {
            context.dataStore.edit { prefs ->
                prefs[PreferencesKeys.QUICK_DROP_HISTORY] = serialized
            }
        }
    }

    internal fun serializeJson(items: List<QuickDropHistoryItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("dropId", item.dropId)
                    .put("pinCode", item.pinCode)
                    .put("fileName", item.fileName)
                    .put("appName", item.appName)
                    .put("fileSize", item.fileSize)
                    .put("createdAtEpochMs", item.createdAtEpochMs)
                    .put("expiresAtEpochMs", item.expiresAtEpochMs)
                    .put("packageName", item.packageName)
                    .put("iconPath", item.iconPath),
            )
        }
        return arr.toString()
    }

    internal fun parseJson(raw: String, nowMs: Long = System.currentTimeMillis()): List<QuickDropHistoryItem> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val dropId = obj.optString("dropId").trim()
                    val pinCode = obj.optString("pinCode").trim()
                    if (dropId.isEmpty() || pinCode.isEmpty()) continue
                    val expiresAt = obj.optLong("expiresAtEpochMs", 0L)
                    val remaining = ((expiresAt - nowMs) / 1000L).toInt().coerceAtLeast(0)
                    add(
                        QuickDropHistoryItem(
                            dropId = dropId,
                            pinCode = pinCode,
                            fileName = obj.optString("fileName"),
                            appName = obj.optString("appName").ifBlank { obj.optString("fileName") },
                            fileSize = obj.optLong("fileSize", 0L),
                            createdAtEpochMs = obj.optLong("createdAtEpochMs", 0L),
                            expiresAtEpochMs = expiresAt,
                            remainingSeconds = remaining,
                            packageName = obj.optString("packageName"),
                            iconPath = obj.optString("iconPath"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
