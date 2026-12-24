package app.pwhs.universalinstaller.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignatureCertInfoTest {

    @Test
    fun formattedFingerprints_uppercaseColonSeparated() {
        val info = SignatureCertInfo(
            subject = "CN=Example, O=Acme",
            issuer = "CN=Example, O=Acme",
            sha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            sha1 = "aabbccddeeff",
            algorithm = "SHA256withRSA",
            validFromMs = 1_700_000_000_000L,
            validUntilMs = 1_800_000_000_000L,
            md5 = "00112233aabb",
            serialNumber = "DEADBEEF",
            publicKeyAlgorithm = "RSA",
            publicKeyBitLength = 2048,
            version = 3,
            signingSchemes = listOf("v1", "v2", "v3"),
            isSelfSigned = true,
            isDebugCertificate = false,
        )

        assertEquals(
            "01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF",
            info.formattedSha256,
        )
        assertEquals("AA:BB:CC:DD:EE:FF", info.formattedSha1)
        assertEquals("00:11:22:33:AA:BB", info.formattedMd5)
    }

    @Test
    fun extractCertInfoFromBytes_emptyOrInvalid_returnsNull() {
        assertNull(SignatureCheck.extractCertInfoFromBytes(byteArrayOf()))
        assertNull(SignatureCheck.extractCertInfoFromBytes(byteArrayOf(1, 2, 3, 4)))
    }
}
