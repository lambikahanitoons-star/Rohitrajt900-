package com.example.engine

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SigningKeyInfo(
    val sha256Formatted: String,
    val sha1Formatted: String,
    val subject: String,
    val algorithm: String = "RSA-2048"
)

class SigningKeyManager(private val context: Context) {

    private val keystoreFile: File
        get() {
            val dir = File(context.filesDir, "keystore")
            if (!dir.exists()) dir.mkdirs()
            return File(dir, "signing_key.p12")
        }

    private val storePassword = charArrayOf('w', 'e', 'b', '2', 'a', 'p', 'k')
    private val keyAlias = "upload"

    suspend fun getOrCreateKeyInfo(): SigningKeyInfo = withContext(Dispatchers.IO) {
        val (_, cert) = loadOrGeneratePair()
        toInfo(cert)
    }

    suspend fun rotateKey(): SigningKeyInfo = withContext(Dispatchers.IO) {
        if (keystoreFile.exists()) keystoreFile.delete()
        val (_, cert) = generateAndSavePair()
        toInfo(cert)
    }

    fun loadOrGeneratePair(): Pair<PrivateKey, X509Certificate> {
        val file = keystoreFile
        if (file.exists()) {
            runCatching {
                val ks = KeyStore.getInstance("PKCS12")
                file.inputStream().use { ks.load(it, storePassword) }
                val key = ks.getKey(keyAlias, storePassword) as PrivateKey
                val cert = ks.getCertificate(keyAlias) as X509Certificate
                return key to cert
            }
        }
        return generateAndSavePair()
    }

    private fun generateAndSavePair(): Pair<PrivateKey, X509Certificate> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val pair = kpg.generateKeyPair()
        val cert = createSelfSignedX509(pair)
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, storePassword)
        ks.setKeyEntry(keyAlias, pair.private, storePassword, arrayOf(cert))
        keystoreFile.outputStream().use { ks.store(it, storePassword) }
        return pair.private to cert
    }

    fun toInfo(cert: X509Certificate): SigningKeyInfo {
        val encoded = cert.encoded
        val sha256 = MessageDigest.getInstance("SHA-256").digest(encoded)
            .joinToString(":") { "%02X".format(it) }
        val sha1 = MessageDigest.getInstance("SHA-1").digest(encoded)
            .joinToString(":") { "%02X".format(it) }
        return SigningKeyInfo(
            sha256Formatted = sha256,
            sha1Formatted = sha1,
            subject = cert.subjectX500Principal.name
        )
    }

    /**
     * Generates a valid DER-encoded PKCS#7 / CMS SignedData block for META-INF/CERT.RSA
     * using SHA256withRSA over the provided CERT.SF bytes.
     */
    fun createPkcs7SignedData(sfBytes: ByteArray, privateKey: PrivateKey, cert: X509Certificate): ByteArray {
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(privateKey)
        sig.update(sfBytes)
        val signatureBytes = sig.sign()

        // OIDs
        val oidSignedData = derOid(1, 2, 840, 113549, 1, 7, 2)
        val oidData = derOid(1, 2, 840, 113549, 1, 7, 1)
        val oidSha256 = derOid(2, 16, 840, 1, 101, 3, 4, 2, 1)
        val oidRsaEncryption = derOid(1, 2, 840, 113549, 1, 1, 1)

        val sha256AlgId = derSeq(oidSha256, derNull())
        val rsaAlgId = derSeq(oidRsaEncryption, derNull())
        val digestAlgorithms = derSet(sha256AlgId)
        val encapContentInfo = derSeq(oidData)
        val certificates = derTag(0xA0, cert.encoded)

        val issuerAndSerial = derSeq(
            cert.issuerX500Principal.encoded,
            derInteger(cert.serialNumber)
        )
        val signerInfo = derSeq(
            derInteger(BigInteger.ONE),
            issuerAndSerial,
            sha256AlgId,
            rsaAlgId,
            derOctetString(signatureBytes)
        )
        val signerInfos = derSet(signerInfo)

        val signedData = derSeq(
            derInteger(BigInteger.ONE),
            digestAlgorithms,
            encapContentInfo,
            certificates,
            signerInfos
        )

        return derSeq(oidSignedData, derTag(0xA0, signedData))
    }

    private fun createSelfSignedX509(pair: KeyPair): X509Certificate {
        val now = Date()
        val notAfter = Date(now.time + 1000L * 60 * 60 * 24 * 365 * 25) // 25 years
        val serial = BigInteger(64, SecureRandom()).abs().max(BigInteger.ONE)

        val dn = derSeq(
            derSet(derSeq(derOid(2, 5, 4, 3), derUtf8String("Web2APK Builder"))),
            derSet(derSeq(derOid(2, 5, 4, 10), derUtf8String("Web2APK"))),
            derSet(derSeq(derOid(2, 5, 4, 6), derPrintableString("US")))
        )

        val sha256WithRsa = derSeq(derOid(1, 2, 840, 113549, 1, 1, 11), derNull())
        val validity = derSeq(derUtcTime(now), derUtcTime(notAfter))
        val spki = pair.public.encoded // Already SubjectPublicKeyInfo DER

        val tbsCert = derSeq(
            derTag(0xA0, derInteger(BigInteger.valueOf(2))), // v3
            derInteger(serial),
            sha256WithRsa,
            dn,
            validity,
            dn,
            spki
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(pair.private)
        signer.update(tbsCert)
        val signature = signer.sign()

        val certDer = derSeq(
            tbsCert,
            sha256WithRsa,
            derBitString(signature)
        )

        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
    }

    // ---- ASN.1 DER Helpers ----
    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        writeDerLength(out, content.size)
        out.write(content)
        return out.toByteArray()
    }

    private fun derSeq(vararg items: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        items.forEach { body.write(it) }
        return derTag(0x30, body.toByteArray())
    }

    private fun derSet(vararg items: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        items.forEach { body.write(it) }
        return derTag(0x31, body.toByteArray())
    }

    private fun derInteger(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())
    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)
    private fun derOctetString(bytes: ByteArray): ByteArray = derTag(0x04, bytes)
    private fun derUtf8String(s: String): ByteArray = derTag(0x0C, s.toByteArray(StandardCharsets.UTF_8))
    private fun derPrintableString(s: String): ByteArray = derTag(0x13, s.toByteArray(StandardCharsets.US_ASCII))

    private fun derBitString(bytes: ByteArray): ByteArray {
        val payload = ByteArray(bytes.size + 1)
        payload[0] = 0
        System.arraycopy(bytes, 0, payload, 1, bytes.size)
        return derTag(0x03, payload)
    }

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTag(0x17, fmt.format(date).toByteArray(StandardCharsets.US_ASCII))
    }

    private fun derOid(vararg arcs: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = ArrayDeque<Int>()
            stack.addFirst(v and 0x7F)
            v = v ushr 7
            while (v > 0) {
                stack.addFirst((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            stack.forEach { out.write(it) }
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun writeDerLength(out: ByteArrayOutputStream, len: Int) {
        if (len < 128) {
            out.write(len)
        } else {
            val bytes = mutableListOf<Int>()
            var rem = len
            while (rem > 0) {
                bytes.add(0, rem and 0xFF)
                rem = rem ushr 8
            }
            out.write(0x80 or bytes.size)
            bytes.forEach { out.write(it) }
        }
    }
}
