package app.pwhs.universalinstaller.util

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.DSAPublicKey
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey

data class SignatureCertInfo(
    val subject: String,
    val issuer: String,
    val sha256: String,
    val sha1: String,
    val algorithm: String,
    val validFromMs: Long,
    val validUntilMs: Long,
    val md5: String = "",
    val serialNumber: String = "",
    val publicKeyAlgorithm: String = "",
    val publicKeyBitLength: Int = 0,
    val version: Int = 0,
    val signingSchemes: List<String> = emptyList(),
    val isSelfSigned: Boolean = false,
    val isDebugCertificate: Boolean = false,
) {
    /** Formatted colon-separated uppercase SHA-256 fingerprint (e.g. `AB:CD:EF:...`). */
    val formattedSha256: String
        get() = sha256.uppercase().chunked(2).joinToString(":")

    val formattedSha1: String
        get() = sha1.uppercase().chunked(2).joinToString(":")

    val formattedMd5: String
        get() = md5.uppercase().chunked(2).joinToString(":")
}

/**
 * Answers whether an APK can update the copy already installed, or whether Android will reject it
 * because the two were signed with different keys.
 *
 * Worth doing before the install rather than after: a signature mismatch is the one install failure
 * no option can bypass, and the platform only reports it as a generic "conflict" once the session
 * has already failed.
 */
object SignatureCheck {

    /** Flag to add to `getPackageArchiveInfo` so [isMismatch] has certificates to compare. */
    val archiveFlag: Int
        @Suppress("DEPRECATION")
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }

    /**
     * - `false` — the APK can update [packageName] (or nothing is installed under that name).
     * - `true` — signed with a different key; the install will fail until the old app is removed.
     * - `null` — **couldn't tell.** Callers must treat this as "no warning", never as a mismatch.
     *   Certificate extraction fails on real devices (see the `getPackageArchiveInfo` fallback in
     *   InstallViewModel), and a false alarm on every install is far worse than a missed one.
     */
    fun isMismatch(context: Context, packageName: String, archive: PackageInfo?): Boolean? {
        if (packageName.isBlank() || archive == null) return null
        val pm = context.packageManager
        // Nothing installed under this name — no update, so nothing to mismatch with.
        if (!isInstalled(pm, packageName)) return false

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signers = archive.signingInfo?.apkContentsSigners
                if (signers.isNullOrEmpty()) return null
                // Ask the platform rather than comparing certificate bytes ourselves: a developer
                // who rotated their signing key has a new cert that the installed package still
                // accepts, and a raw set comparison would flag every one of those as a mismatch.
                val accepted = signers.any { signature ->
                    pm.hasSigningCertificate(
                        packageName,
                        signature.toByteArray(),
                        PackageManager.CERT_INPUT_RAW_X509,
                    )
                }
                !accepted
            } else {
                @Suppress("DEPRECATION")
                val archiveSigs = archive.signatures?.map { it.toCharsString() }?.toSet()
                @Suppress("DEPRECATION")
                val installedSigs = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                    .signatures?.map { it.toCharsString() }?.toSet()
                if (archiveSigs.isNullOrEmpty() || installedSigs.isNullOrEmpty()) return null
                // No rotation support before API 28 anyway, so an exact comparison is the answer.
                archiveSigs != installedSigs
            }
        } catch (e: Exception) {
            Timber.w(e, "Could not compare signatures for $packageName")
            null
        }
    }

    /** Whether anything is installed under [packageName] right now. */
    fun isInstalled(context: Context, packageName: String): Boolean =
        packageName.isNotBlank() && isInstalled(context.packageManager, packageName)

    /** Computes the lowercase hex SHA-256 hash of the first signing certificate in [archive]. */
    fun extractCertSha256(archive: PackageInfo?): String {
        return try {
            val rawCert = firstSignerBytes(archive) ?: return ""
            MessageDigest.getInstance("SHA-256")
                .digest(rawCert)
                .joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            Timber.w(e, "Could not extract cert SHA-256")
            ""
        }
    }

    /** Parses detailed X.509 metadata from raw DER certificate bytes. */
    fun extractCertInfoFromBytes(
        rawCert: ByteArray,
        signingSchemes: List<String> = emptyList(),
    ): SignatureCertInfo? {
        if (rawCert.isEmpty()) return null
        return try {
            val factory = CertificateFactory.getInstance("X.509")
            val x509 = factory.generateCertificate(ByteArrayInputStream(rawCert)) as? X509Certificate
                ?: return null
            val sha256 = MessageDigest.getInstance("SHA-256")
                .digest(rawCert)
                .joinToString("") { "%02x".format(it) }
            val sha1 = MessageDigest.getInstance("SHA-1")
                .digest(rawCert)
                .joinToString("") { "%02x".format(it) }
            val md5 = MessageDigest.getInstance("MD5")
                .digest(rawCert)
                .joinToString("") { "%02x".format(it) }
            val subject = x509.subjectX500Principal?.name.orEmpty()
            val issuer = x509.issuerX500Principal?.name.orEmpty()
            val pubKey = x509.publicKey
            val keyBitLength = when (pubKey) {
                is RSAPublicKey -> pubKey.modulus.bitLength()
                is ECPublicKey -> pubKey.params?.order?.bitLength() ?: 0
                is DSAPublicKey -> pubKey.params?.p?.bitLength() ?: 0
                else -> 0
            }
            val serialHex = x509.serialNumber?.toString(16)?.uppercase().orEmpty()
            val isSelfSigned = subject.isNotBlank() && subject == issuer
            val isDebug = subject.contains("CN=Android Debug", ignoreCase = true) &&
                subject.contains("O=Android", ignoreCase = true)
            SignatureCertInfo(
                subject = subject,
                issuer = issuer,
                sha256 = sha256,
                sha1 = sha1,
                algorithm = x509.sigAlgName.orEmpty(),
                validFromMs = x509.notBefore?.time ?: 0L,
                validUntilMs = x509.notAfter?.time ?: 0L,
                md5 = md5,
                serialNumber = serialHex,
                publicKeyAlgorithm = pubKey?.algorithm.orEmpty(),
                publicKeyBitLength = keyBitLength,
                version = x509.version,
                signingSchemes = signingSchemes,
                isSelfSigned = isSelfSigned,
                isDebugCertificate = isDebug,
            )
        } catch (e: Exception) {
            Timber.w(e, "Could not parse X.509 certificate info")
            null
        }
    }

    /** Parses detailed X.509 metadata from the first signing certificate of [archive]. */
    fun extractCertInfo(
        archive: PackageInfo?,
        signingSchemes: List<String> = emptyList(),
    ): SignatureCertInfo? {
        return try {
            val rawCert = firstSignerBytes(archive) ?: return null
            extractCertInfoFromBytes(rawCert, signingSchemes)
        } catch (e: Exception) {
            Timber.w(e, "Could not extract certificate bytes")
            null
        }
    }

    /** Extracts X.509 certificate metadata for the currently installed [packageName], if present. */
    fun extractInstalledCertInfo(context: Context, packageName: String): SignatureCertInfo? {
        if (packageName.isBlank()) return null
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(archiveFlag.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, archiveFlag)
            }
            extractCertInfo(pkgInfo)
        } catch (e: Exception) {
            Timber.w(e, "Could not extract installed cert info for $packageName")
            null
        }
    }

    private fun firstSignerBytes(archive: PackageInfo?): ByteArray? {
        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive?.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            archive?.signatures
        }
        return signers?.firstOrNull()?.toByteArray()
    }

    private fun isInstalled(pm: PackageManager, packageName: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION") pm.getPackageInfo(packageName, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}
