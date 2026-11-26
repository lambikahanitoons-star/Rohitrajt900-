package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Base64
import com.example.data.model.ExportFormat
import com.example.data.model.ProjectEntity
import com.example.data.model.ScreenRotation
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class BuildPackageResult(
    val apkFile: File?,
    val aabFile: File?,
    val srcZipFile: File?,
    val sha256Fingerprint: String
)

class ApkAabPackager(
    private val context: Context,
    private val signingKeyManager: SigningKeyManager
) {

    suspend fun buildPackages(
        project: ProjectEntity,
        projectDir: File,
        buildsDir: File,
        format: ExportFormat,
        onProgress: (String) -> Unit
    ): BuildPackageResult = withContext(Dispatchers.IO) {
        onProgress("Loading RSA-2048 signing certificate...")
        val (privateKey, cert) = signingKeyManager.loadOrGeneratePair()
        val keyInfo = signingKeyManager.toInfo(cert)

        onProgress("Compiling manifest, resources, and web/PHP assets...")
        val iconPng = renderProjectIconPng(project)
        val configJson = buildRuntimeConfigJson(project).toByteArray(StandardCharsets.UTF_8)
        val webAssets = collectWebAssets(projectDir)

        val orientationCode = when (project.screenRotationEnum()) {
            ScreenRotation.PORTRAIT -> 1
            ScreenRotation.LANDSCAPE -> 0
            ScreenRotation.AUTO_ROTATE -> -1
        }
        val manifestCfg = AndroidBinaryEncoder.ManifestConfig(
            packageName = project.packageName,
            appName = project.name,
            versionCode = project.versionCode,
            versionName = project.versionName,
            screenOrientationCode = orientationCode
        )

        val stamp = System.currentTimeMillis()
        val safeName = project.name.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifEmpty { "app" }

        var apkOut: File? = null
        var aabOut: File? = null

        if (format == ExportFormat.APK_ONLY || format == ExportFormat.APK_AND_AAB) {
            onProgress("Packaging & signing .APK (v1 + v2 RSA-2048)...")
            val apkEntries = linkedMapOf<String, ByteArray>()
            apkEntries["AndroidManifest.xml"] = AndroidBinaryEncoder.encodeBinaryManifest(manifestCfg)
            apkEntries["resources.arsc"] = AndroidBinaryEncoder.encodeResourcesArsc(project.packageName, project.name)
            apkEntries["classes.dex"] = AndroidBinaryEncoder.encodeMinimalDex(project.packageName)
            apkEntries["res/mipmap-xxhdpi-v4/ic_launcher.png"] = iconPng
            apkEntries["assets/web2apk_config.json"] = configJson
            for ((rel, bytes) in webAssets) {
                apkEntries["assets/www/$rel"] = bytes
            }

            val unsignedAndV1 = buildSignedZip(apkEntries, privateKey, cert)
            val v2Signed = injectApkV2SignatureBlock(unsignedAndV1, privateKey, cert)
            val dest = File(buildsDir, "${safeName}_v${project.versionName}_${stamp}.apk")
            dest.writeBytes(v2Signed)
            apkOut = dest
        }

        if (format == ExportFormat.AAB_ONLY || format == ExportFormat.APK_AND_AAB) {
            onProgress("Packaging & signing .AAB bundle...")
            val aabEntries = linkedMapOf<String, ByteArray>()
            aabEntries["BundleConfig.pb"] = AndroidBinaryEncoder.encodeBundleConfigPb()
            aabEntries["base/manifest/AndroidManifest.xml"] = AndroidBinaryEncoder.encodeProtoManifest(manifestCfg)
            aabEntries["base/dex/classes.dex"] = AndroidBinaryEncoder.encodeMinimalDex(project.packageName)
            aabEntries["base/resources.pb"] = AndroidBinaryEncoder.encodeProtoResourcesPb(project.packageName)
            aabEntries["base/res/mipmap-xxhdpi-v4/ic_launcher.png"] = iconPng
            aabEntries["base/assets/web2apk_config.json"] = configJson
            for ((rel, bytes) in webAssets) {
                aabEntries["base/assets/www/$rel"] = bytes
            }

            val signedAab = buildSignedZip(aabEntries, privateKey, cert)
            val dest = File(buildsDir, "${safeName}_v${project.versionName}_${stamp}.aab")
            dest.writeBytes(signedAab)
            aabOut = dest
        }

        onProgress("Generating Android Gradle source (src) project...")
        val srcZip = AndroidSourceExporter.exportSourceZip(
            project = project,
            projectDir = projectDir,
            buildsDir = buildsDir,
            iconPng = iconPng,
            configJson = configJson
        )

        onProgress("Build complete!")
        BuildPackageResult(
            apkFile = apkOut,
            aabFile = aabOut,
            srcZipFile = srcZip,
            sha256Fingerprint = keyInfo.sha256Formatted
        )
    }

    private fun collectWebAssets(projectDir: File): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        if (!projectDir.exists()) return out
        projectDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val rel = file.relativeTo(projectDir).path.replace(File.separatorChar, '/')
            out[rel] = file.readBytes()
        }
        return out
    }

    private fun buildRuntimeConfigJson(project: ProjectEntity): String = JSONObject().apply {
        put("appName", project.name)
        put("packageName", project.packageName)
        put("versionName", project.versionName)
        put("versionCode", project.versionCode)
        put("homepage", project.homepage)
        put("targetUrl", project.targetUrl)
        put("isUrlProject", project.isUrlProject)
        put("offlineSnapshot", project.offlineSnapshot)
        put("titleBarColor", project.titleBarColorHex)
        put("screenRotation", project.screenRotation)
        put("fullscreenMode", project.fullscreenMode)
        put("hideTitleBar", project.hideTitleBar)
        put("allowLongPress", project.allowLongPress)
        put("showLoadingUi", project.showLoadingUi)
        put("allowZoom", project.allowZoom)
        put("pcMode", project.pcMode)
        put("mediaAutoplay", project.mediaAutoplay)
        put("swipeToRefresh", project.swipeToRefresh)
        put("externalLinksInBrowser", project.externalLinksInBrowser)
        put("enableJavaScript", project.enableJavaScript)
        put("enablePhpRuntime", project.enablePhpRuntime)
        put("nativeBottomBar", project.nativeBottomBar)
        put("bottomBarTabs", project.bottomBarTabsJson)
    }.toString(2)

    private fun renderProjectIconPng(project: ProjectEntity): ByteArray {
        if (!project.customIconPath.isNullOrBlank()) {
            val f = File(project.customIconPath)
            if (f.exists()) {
                val decoded = BitmapFactory.decodeFile(f.absolutePath)
                if (decoded != null) {
                    val scaled = Bitmap.createScaledBitmap(decoded, 192, 192, true)
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                    return out.toByteArray()
                }
            }
        }
        val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgColor = runCatching { Color.parseColor(project.iconColorHex) }.getOrDefault(Color.parseColor("#E11D48"))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.color = bgColor
        canvas.drawRoundRect(RectF(18f, 18f, 158f, 166f), 34f, 34f, paint)

        paint.color = Color.WHITE
        paint.textSize = 54f
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        canvas.drawText("</>", 88f, 110f, paint)

        paint.color = Color.parseColor("#10B981")
        canvas.drawCircle(148f, 146f, 28f, paint)

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun buildSignedZip(
        entries: Map<String, ByteArray>,
        privateKey: PrivateKey,
        cert: X509Certificate
    ): ByteArray {
        val manifestSb = StringBuilder("Manifest-Version: 1.0\r\nCreated-By: Web2APK Studio 1.0\r\n\r\n")
        val sfEntriesSb = StringBuilder()

        for ((name, bytes) in entries) {
            val sha256B64 = Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(bytes),
                Base64.NO_WRAP
            )
            val entryBlock = "Name: $name\r\nSHA-256-Digest: $sha256B64\r\n\r\n"
            manifestSb.append(entryBlock)

            val entrySectionDigest = Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(entryBlock.toByteArray(StandardCharsets.UTF_8)),
                Base64.NO_WRAP
            )
            sfEntriesSb.append("Name: $name\r\nSHA-256-Digest: $entrySectionDigest\r\n\r\n")
        }

        val manifestBytes = manifestSb.toString().toByteArray(StandardCharsets.UTF_8)
        val manifestDigestB64 = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(manifestBytes),
            Base64.NO_WRAP
        )
        val sfText = buildString {
            append("Signature-Version: 1.0\r\n")
            append("Created-By: Web2APK Studio 1.0\r\n")
            append("SHA-256-Digest-Manifest: $manifestDigestB64\r\n\r\n")
            append(sfEntriesSb)
        }
        val sfBytes = sfText.toByteArray(StandardCharsets.UTF_8)
        val certRsaBytes = signingKeyManager.createPkcs7SignedData(sfBytes, privateKey, cert)

        val zipOut = ByteArrayOutputStream()
        ZipOutputStream(zipOut).use { zos ->
            fun writeEntry(name: String, data: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
            writeEntry("META-INF/MANIFEST.MF", manifestBytes)
            writeEntry("META-INF/CERT.SF", sfBytes)
            writeEntry("META-INF/CERT.RSA", certRsaBytes)
            for ((name, data) in entries) {
                writeEntry(name, data)
            }
        }
        return zipOut.toByteArray()
    }

    /**
     * Inserts a real APK Signature Scheme v2 Signing Block ("APK Sig Block 42")
     * immediately before the ZIP Central Directory and updates the EOCD offset.
     */
    private fun injectApkV2SignatureBlock(
        zipBytes: ByteArray,
        privateKey: PrivateKey,
        cert: X509Certificate
    ): ByteArray {
        val eocdOffset = findEocdOffset(zipBytes)
        if (eocdOffset < 0) return zipBytes

        val eocdBuf = ByteBuffer.wrap(zipBytes, eocdOffset, zipBytes.size - eocdOffset)
            .order(ByteOrder.LITTLE_ENDIAN)
        val cdSize = eocdBuf.getInt(12)
        val cdOffset = eocdBuf.getInt(16)
        if (cdOffset <= 0 || cdOffset + cdSize > eocdOffset) return zipBytes

        val section1 = zipBytes.copyOfRange(0, cdOffset)
        val section3 = zipBytes.copyOfRange(cdOffset, eocdOffset)
        val eocdCopy = zipBytes.copyOfRange(eocdOffset, zipBytes.size)

        // Compute APK v2 SHA-256 digest over chunks (1MB chunks with 0x5a prefix + chunk len)
        val contentDigest = computeApkV2ContentDigest(section1, section3, eocdCopy)

        val signedData = lengthPrefixedBytes(
            // digests: sequence of (algId=0x0103 RSA-PKCS1-SHA256, digest)
            lengthPrefixedBytes(
                lengthPrefixedBytes(
                    int32(0x0103) + lengthPrefixedBytes(contentDigest)
                )
            ) +
            // certificates
            lengthPrefixedBytes(lengthPrefixedBytes(cert.encoded)) +
            // additional attributes (empty)
            int32(0)
        )

        val signatureAlg = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(signedData)
        }.sign()

        val signatures = lengthPrefixedBytes(
            lengthPrefixedBytes(int32(0x0103) + lengthPrefixedBytes(signatureAlg))
        )
        val pubKey = lengthPrefixedBytes(cert.publicKey.encoded)
        val signer = lengthPrefixedBytes(signedData + signatures + pubKey)
        val apkSigSchemeV2Value = lengthPrefixedBytes(signer)

        // Pair: uint64 size + uint32 id (0x7109871a) + value
        val pairContent = int32(0x7109871A) + apkSigSchemeV2Value
        val pairBlock = int64(pairContent.size.toLong()) + pairContent

        val blockSizeAfterFirstField = pairBlock.size + 8 + 16 // pairs + uint64 size + 16-byte magic
        val signingBlock = ByteBuffer.allocate(8 + blockSizeAfterFirstField)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                putLong(blockSizeAfterFirstField.toLong())
                put(pairBlock)
                putLong(blockSizeAfterFirstField.toLong())
                put("APK Sig Block 42".toByteArray(StandardCharsets.US_ASCII))
            }.array()

        // Update Central Directory offset in EOCD
        val newCdOffset = cdOffset + signingBlock.size
        ByteBuffer.wrap(eocdCopy).order(ByteOrder.LITTLE_ENDIAN).putInt(16, newCdOffset)

        return ByteArrayOutputStream(zipBytes.size + signingBlock.size).apply {
            write(section1)
            write(signingBlock)
            write(section3)
            write(eocdCopy)
        }.toByteArray()
    }

    private fun computeApkV2ContentDigest(s1: ByteArray, s3: ByteArray, eocd: ByteArray): ByteArray {
        val eocdZeroed = eocd.copyOf()
        // In v2, EOCD CD offset is set to original CD offset for digest, which is already s1.size
        ByteBuffer.wrap(eocdZeroed).order(ByteOrder.LITTLE_ENDIAN).putInt(16, s1.size)

        fun chunkDigests(data: ByteArray): List<ByteArray> {
            val list = mutableListOf<ByteArray>()
            var off = 0
            val chunkMax = 1024 * 1024
            if (data.isEmpty()) return list
            while (off < data.size) {
                val len = minOf(chunkMax, data.size - off)
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xA5.toByte())
                md.update(int32(len))
                md.update(data, off, len)
                list.add(md.digest())
                off += len
            }
            return list
        }

        val allChunks = chunkDigests(s1) + chunkDigests(s3) + chunkDigests(eocdZeroed)
        val top = MessageDigest.getInstance("SHA-256")
        top.update(0x5A.toByte())
        top.update(int32(allChunks.size))
        allChunks.forEach { top.update(it) }
        return top.digest()
    }

    private fun findEocdOffset(bytes: ByteArray): Int {
        val minOff = maxOf(0, bytes.size - 65557)
        for (i in bytes.size - 22 downTo minOff) {
            if (bytes[i] == 0x50.toByte() &&
                bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x05.toByte() &&
                bytes[i + 3] == 0x06.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    private fun int32(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun int64(v: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array()

    private fun lengthPrefixedBytes(data: ByteArray): ByteArray = int32(data.size) + data
}
