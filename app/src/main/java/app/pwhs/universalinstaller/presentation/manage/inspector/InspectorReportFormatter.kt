package app.pwhs.universalinstaller.presentation.manage.inspector

internal object InspectorReportFormatter {

    fun formatMarkdownReport(uiState: AppInspectorUiState): String {
        val ov = uiState.overview ?: return "No inspection data loaded."
        val analysis = uiState.securityAnalysis
        val flags = uiState.manifestFlags

        return buildString {
            appendLine("# ${ov.appName} (`${ov.packageName}`)")
            appendLine()
            appendLine("## Overview")
            appendLine("- **Version:** ${ov.versionName.ifBlank { "—" }} (${ov.versionCode})")
            appendLine("- **SDK:** Min ${ov.minSdk} · Target ${ov.targetSdk}" + if (ov.compileSdk > 0) " · Compile ${ov.compileSdk}" else "")
            appendLine("- **ABIs:** ${if (ov.abis.isEmpty()) "Architecture independent" else ov.abis.joinToString(", ")}")
            appendLine("- **Splits:** ${uiState.splits.size} (${formatBytes(ov.totalApkBytes)})")
            analysis?.buildMetadata?.agpVersion?.let { appendLine("- **AGP Version:** $it") }
            ov.installerPackage?.let { appendLine("- **Installer:** `$it`") }

            if (analysis != null) {
                if (analysis.buildMetadata.signingSchemes.isNotEmpty()) {
                    appendLine("- **Signing Schemes:** ${analysis.buildMetadata.signingSchemes.joinToString(", ")}")
                }
                if (analysis.apkSha256.isNotBlank()) appendLine("- **Base APK SHA-256:** `${analysis.apkSha256}`")
                if (analysis.apkMd5.isNotBlank()) appendLine("- **Base APK MD5:** `${analysis.apkMd5}`")
                appendLine("- **DEX / Native:** ${analysis.dexCount} DEX · ${analysis.nativeLibCount} `.so`")
            }

            if (uiState.certificates.isNotEmpty()) {
                appendLine()
                appendLine("## Signing Certificates")
                uiState.certificates.forEachIndexed { idx, cert ->
                    appendLine("### Certificate #${idx + 1}")
                    appendLine("- **SHA-256:** `${cert.sha256}`")
                    appendLine("- **SHA-1:** `${cert.sha1}`")
                    appendLine("- **MD5:** `${cert.md5}`")
                    appendLine("- **Subject:** ${cert.subject}")
                    appendLine("- **Debug Cert:** ${if (cert.isDebugCert) "Yes" else "No"}")
                }
            }

            if (flags != null) {
                val unprotectedExported = uiState.components.count { it.exported && it.permission.isNullOrBlank() }
                appendLine()
                appendLine("## Manifest Security Flags")
                appendLine("- **debuggable:** ${flags.isDebuggable}")
                appendLine("- **usesCleartextTraffic:** ${flags.usesCleartextTraffic}")
                appendLine("- **allowBackup:** ${flags.allowBackup}")
                appendLine("- **networkSecurityConfig:** ${flags.hasNetworkSecurityConfig}")
                appendLine("- **testOnly:** ${flags.isTestOnly}")
                appendLine("- **extractNativeLibs:** ${flags.extractNativeLibs}")
                appendLine("- **Unprotected exported components:** $unprotectedExported")
            }

            if (analysis != null) {
                appendLine()
                appendLine("## 16 KB Page Size (Android 15+)")
                appendLine("- **Status:** ${analysis.pageAlignment.status.name}")
                if (analysis.pageAlignment.unalignedLibs.isNotEmpty()) {
                    analysis.pageAlignment.unalignedLibs.take(20).forEach { lib ->
                        val reason = buildString {
                            if (lib.alignBytes != null && lib.alignBytes < 16384L) append("ELF ${lib.alignBytes}B")
                            if (!lib.zipAligned16Kb) {
                                if (isNotEmpty()) append(", ")
                                append("ZIP unaligned STORED")
                            }
                        }
                        appendLine("  - `${lib.abi}/${lib.name}` ($reason)")
                    }
                }

                appendLine()
                appendLine("## Trackers (Exodus · ${analysis.trackers.size})")
                if (analysis.trackers.isEmpty()) {
                    appendLine("- None detected")
                } else {
                    analysis.trackers.forEach { t ->
                        val cats = if (t.categories.isNotEmpty()) " (${t.categories.joinToString(", ")})" else ""
                        appendLine("- ${t.name}$cats")
                    }
                }

                if (analysis.detectedTech.isNotEmpty()) {
                    appendLine()
                    appendLine("## Tech Stack")
                    appendLine("- ${analysis.detectedTech.joinToString(", ") { it.name }}")
                }

                if (analysis.nativeLibs.isNotEmpty()) {
                    appendLine()
                    appendLine("## Native Libraries (Top ${minOf(20, analysis.nativeLibs.size)} of ${analysis.nativeLibs.size})")
                    analysis.nativeLibs.take(20).forEach { lib ->
                        val tag = lib.tag?.let { " [${it.name}]" }.orEmpty()
                        appendLine("- `${lib.abi}/${lib.name}` (${formatBytes(lib.sizeBytes)})$tag")
                    }
                }

                if (analysis.buildMetadata.libraryVersions.isNotEmpty()) {
                    appendLine()
                    appendLine("## Jetpack / Library Versions")
                    analysis.buildMetadata.libraryVersions.take(20).forEach { lv ->
                        appendLine("- ${lv.name}: `${lv.version}`")
                    }
                }
            }

            appendLine()
            appendLine("## Components Summary")
            val acts = uiState.components.count { it.type == ComponentType.Activity }
            val srvs = uiState.components.count { it.type == ComponentType.Service }
            val rcvs = uiState.components.count { it.type == ComponentType.Receiver }
            val prvs = uiState.components.count { it.type == ComponentType.Provider }
            appendLine("- Activities: $acts · Services: $srvs · Receivers: $rcvs · Providers: $prvs · Deep Links: ${uiState.deepLinks.size}")
        }.trimEnd()
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format("%.1f KB", kb)
        return String.format("%.1f MB", kb / 1024.0)
    }
}
