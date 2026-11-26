package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class PackageInspectionReport(
    val fileName: String,
    val formatType: String, // "APK" or "AAB"
    val fileSizeBytes: Long,
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Int?,
    val minSdk: Int?,
    val targetSdk: Int?,
    val totalEntries: Int,
    val hasDex: Boolean,
    val hasResources: Boolean,
    val hasApkV2Block: Boolean,
    val certSha256: String?,
    val certSha1: String?,
    val certSubject: String?,
    val permissions: List<String>,
    val webAssets: List<String>,
    val runtimeConfigSummary: Map<String, String>
)

class PackageInspector(private val context: Context) {

    suspend fun inspectFile(file: File): PackageInspectionReport = withContext(Dispatchers.IO) {
        val bytes = file.readBytes()
        inspectBytes(file.name, bytes)
    }

    suspend fun inspectUri(uri: Uri): PackageInspectionReport = withContext(Dispatchers.IO) {
        val name = queryFileName(uri) ?: "package.apk"
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Unable to read selected file")
        inspectBytes(name, bytes)
    }

    private fun inspectBytes(fileName: String, rawBytes: ByteArray): PackageInspectionReport {
        var isAab = fileName.endsWith(".aab", ignoreCase = true)
        var manifestBytes: ByteArray? = null
        var certBytes: ByteArray? = null
        var configBytes: ByteArray? = null
        var hasDex = false
        var hasResources = false
        var entryCount = 0
        val webAssets = mutableListOf<String>()

        ZipInputStream(ByteArrayInputStream(rawBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entryCount++
                    val name = entry.name
                    when {
                        name == "BundleConfig.pb" || name.startsWith("base/") -> isAab = true
                    }
                    when {
                        name == "AndroidManifest.xml" || name == "base/manifest/AndroidManifest.xml" -> {
                            manifestBytes = zis.readAllBytesCompat()
                        }
                        name.endsWith(".dex") -> hasDex = true
                        name == "resources.arsc" || name == "base/resources.pb" -> hasResources = true
                        name.startsWith("META-INF/") && (
                            name.endsWith(".RSA", true) ||
                                name.endsWith(".DSA", true) ||
                                name.endsWith(".EC", true)
                            ) -> {
                            certBytes = zis.readAllBytesCompat()
                        }
                        name == "assets/web2apk_config.json" || name == "base/assets/web2apk_config.json" -> {
                            configBytes = zis.readAllBytesCompat()
                        }
                        name.startsWith("assets/www/") -> {
                            webAssets.add(name.removePrefix("assets/www/"))
                        }
                        name.startsWith("base/assets/www/") -> {
                            webAssets.add(name.removePrefix("base/assets/www/"))
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val decodedManifest = manifestBytes?.let { AndroidBinaryEncoder.decodeBinaryManifest(it) }
        val configMap = linkedMapOf<String, String>()
        configBytes?.let { bytes ->
            runCatching {
                val obj = JSONObject(String(bytes))
                obj.keys().forEach { key -> configMap[key] = obj.opt(key)?.toString() ?: "" }
            }
        }

        val certInfo = certBytes?.let { extractCertificateFromPkcs7(it) }
        val hasV2Block = String(rawBytes, Charsets.US_ASCII).contains("APK Sig Block 42")

        return PackageInspectionReport(
            fileName = fileName,
            formatType = if (isAab) "AAB (Android App Bundle)" else "APK (Android Package)",
            fileSizeBytes = rawBytes.size.toLong(),
            packageName = decodedManifest?.packageName ?: configMap["packageName"] ?: "Unknown",
            appLabel = decodedManifest?.appLabel ?: configMap["appName"] ?: fileName.substringBeforeLast('.'),
            versionName = decodedManifest?.versionName ?: configMap["versionName"] ?: "1.0.0",
            versionCode = decodedManifest?.versionCode ?: configMap["versionCode"]?.toIntOrNull(),
            minSdk = decodedManifest?.minSdk ?: 24,
            targetSdk = decodedManifest?.targetSdk ?: 35,
            totalEntries = entryCount,
            hasDex = hasDex,
            hasResources = hasResources,
            hasApkV2Block = hasV2Block,
            certSha256 = certInfo?.first,
            certSha1 = certInfo?.second,
            certSubject = certInfo?.third,
            permissions = decodedManifest?.permissions.orEmpty().ifEmpty {
                listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE")
            },
            webAssets = webAssets.sorted(),
            runtimeConfigSummary = configMap
        )
    }

    private fun extractCertificateFromPkcs7(pkcs7Bytes: ByteArray): Triple<String, String, String>? {
        return runCatching {
            val cf = CertificateFactory.getInstance("X.509")
            val certs = cf.generateCertificates(ByteArrayInputStream(pkcs7Bytes))
            val x509 = certs.firstOrNull() as? X509Certificate ?: return null
            val sha256 = MessageDigest.getInstance("SHA-256").digest(x509.encoded)
                .joinToString(":") { "%02X".format(it) }
            val sha1 = MessageDigest.getInstance("SHA-1").digest(x509.encoded)
                .joinToString(":") { "%02X".format(it) }
            Triple(sha256, sha1, x509.subjectX500Principal.name)
        }.getOrNull()
    }

    private fun InputStream.readAllBytesCompat(): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val read = read(buf)
            if (read <= 0) break
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun queryFileName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
