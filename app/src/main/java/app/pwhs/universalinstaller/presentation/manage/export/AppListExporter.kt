package app.pwhs.universalinstaller.presentation.manage.export

import android.os.Build
import app.pwhs.universalinstaller.domain.model.InstalledApp
import org.json.JSONArray
import org.json.JSONObject

enum class AppExportFormat(val extension: String, val mimeType: String) {
    Json("json", "application/json"),
    Markdown("md", "text/markdown"),
    Text("txt", "text/plain"),
}

object AppListExporter {

    fun storeUrlFor(app: InstalledApp): String = when (app.installerPackage) {
        "org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify" ->
            "https://f-droid.org/packages/${app.packageName}/"
        else ->
            "https://play.google.com/store/apps/details?id=${app.packageName}"
    }

    fun formatAppList(
        apps: List<InstalledApp>,
        format: AppExportFormat,
        exportedAtMillis: Long = System.currentTimeMillis(),
        deviceLabel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
    ): String = when (format) {
        AppExportFormat.Json -> formatJson(apps, exportedAtMillis, deviceLabel)
        AppExportFormat.Markdown -> formatMarkdown(apps, deviceLabel)
        AppExportFormat.Text -> formatText(apps)
    }

    private fun formatJson(
        apps: List<InstalledApp>,
        exportedAtMillis: Long,
        deviceLabel: String,
    ): String {
        val root = JSONObject().apply {
            put("schema", "universal_installer_app_list_v1")
            put("exportedAt", exportedAtMillis)
            put("device", deviceLabel)
            put("count", apps.size)
            put(
                "apps",
                JSONArray().apply {
                    apps.forEach { app ->
                        put(
                            JSONObject().apply {
                                put("appName", app.appName)
                                put("packageName", app.packageName)
                                put("versionName", app.versionName)
                                put("versionCode", app.versionCode)
                                put("sizeBytes", app.sizeBytes)
                                put("isSystemApp", app.isSystemApp)
                                put("enabled", app.enabled)
                                put("installerPackage", app.installerPackage ?: JSONObject.NULL)
                                put("storeUrl", storeUrlFor(app))
                            }
                        )
                    }
                },
            )
        }
        return root.toString(2)
    }

    private fun formatMarkdown(apps: List<InstalledApp>, deviceLabel: String): String = buildString {
        appendLine("# Installed Apps (${apps.size})")
        if (deviceLabel.isNotBlank()) {
            appendLine()
            appendLine("Device: **$deviceLabel**")
        }
        appendLine()
        appendLine("| App | Package | Version | Link |")
        appendLine("|---|---|---|---|")
        apps.forEach { app ->
            val safeName = app.appName.replace("|", "\\|")
            val ver = buildString {
                if (app.versionName.isNotBlank()) append(app.versionName)
                if (app.versionCode > 0L) append(" (${app.versionCode})")
            }.ifBlank { "—" }
            appendLine("| $safeName | `${app.packageName}` | $ver | [Store](${storeUrlFor(app)}) |")
        }
    }

    private fun formatText(apps: List<InstalledApp>): String = buildString {
        apps.forEach { app ->
            val ver = if (app.versionName.isNotBlank()) "v${app.versionName}" else ""
            appendLine("${app.appName} (${app.packageName}) $ver".trim())
            appendLine("  ${storeUrlFor(app)}")
        }
    }
}
