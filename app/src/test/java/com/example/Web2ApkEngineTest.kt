package com.example

import com.example.data.model.ProjectEntity
import com.example.engine.AndroidBinaryEncoder
import com.example.engine.AndroidSourceExporter
import com.example.engine.PhpEngine
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Web2ApkEngineTest {

    @Test
    fun phpEngineEvaluatesVariablesPostArraysAndIncludes() {
        val dir = File(System.getProperty("java.io.tmpdir"), "php_test_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            File(dir, "header.php").writeText("<?php \$brand = 'Web2APK'; ?>")
            val index = File(dir, "index.php")
            index.writeText(
                """
                <?php
                include 'header.php';
                session_start();
                ${'$'}_SESSION['count'] = (${'$'}_SESSION['count'] ?? 0) + 1;
                ${'$'}name = ${'$'}_POST['user'] ?? 'Guest';
                ${'$'}items = ['HTML', 'PHP'];
                echo ${'$'}brand . ':' . ${'$'}name . ':' . count(${'$'}items) . ':' . ${'$'}_SESSION['count'];
                ?>
                """.trimIndent()
            )
            val session = mutableMapOf<String, Any?>()
            val engine = PhpEngine(dir, session)
            val res1 = engine.execute(index, method = "POST", postParams = mapOf("user" to "Shahid"))
            assertEquals(200, res1.statusCode)
            assertEquals("Web2APK:Shahid:2:1", res1.body.trim())

            val res2 = engine.execute(index, method = "GET")
            assertEquals("Web2APK:Guest:2:2", res2.body.trim())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun binaryManifestEncodesAndDecodesCleanly() {
        val bytes = AndroidBinaryEncoder.encodeBinaryManifest(
            AndroidBinaryEncoder.ManifestConfig(
                packageName = "com.mycompany.demoapp",
                appName = "DemoApp",
                versionCode = 7,
                versionName = "2.1.0",
                screenOrientationCode = 1
            )
        )
        val decoded = AndroidBinaryEncoder.decodeBinaryManifest(bytes)
        assertNotNull(decoded)
        assertEquals("com.mycompany.demoapp", decoded!!.packageName)
        assertEquals("DemoApp", decoded.appLabel)
        assertEquals("2.1.0", decoded.versionName)
        assertEquals(7, decoded.versionCode)
        assertEquals(24, decoded.minSdk)
        assertEquals(35, decoded.targetSdk)
        assertTrue(decoded.permissions.contains("android.permission.INTERNET"))
    }

    @Test
    fun dexAndArscAndBundleConfigEncodeValidHeaders() {
        val dex = AndroidBinaryEncoder.encodeMinimalDex("com.mycompany.demoapp")
        assertTrue(dex.size > 112)
        assertEquals('d'.code.toByte(), dex[0])
        assertEquals('e'.code.toByte(), dex[1])
        assertEquals('x'.code.toByte(), dex[2])

        val arsc = AndroidBinaryEncoder.encodeResourcesArsc("com.mycompany.demoapp", "DemoApp")
        assertTrue(arsc.size > 64)

        val pb = AndroidBinaryEncoder.encodeBundleConfigPb()
        assertTrue(pb.isNotEmpty())
    }

    @Test
    fun androidSourceExporterGeneratesCompleteSrcZipWithBottomBar() {
        val tmpRoot = File(System.getProperty("java.io.tmpdir"), "src_test_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        val projDir = File(tmpRoot, "proj").apply { mkdirs() }
        val buildsDir = File(tmpRoot, "builds").apply { mkdirs() }
        try {
            File(projDir, "index.html").writeText("<h1>APKIFY</h1>")
            val project = ProjectEntity(
                id = "p1",
                name = "ShopApp",
                packageName = "com.mycompany.shopapp",
                targetUrl = "https://example.com",
                isUrlProject = true,
                nativeBottomBar = true
            )
            val zip = AndroidSourceExporter.exportSourceZip(
                project = project,
                projectDir = projDir,
                buildsDir = buildsDir,
                iconPng = byteArrayOf(1, 2, 3),
                configJson = "{}".toByteArray()
            )
            assertTrue(zip.exists() && zip.length() > 500)
            val entries = mutableListOf<String>()
            var mainActivityContent = ""
            ZipInputStream(ByteArrayInputStream(zip.readBytes())).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    entries.add(e.name)
                    if (e.name.endsWith("MainActivity.kt")) {
                        mainActivityContent = zis.readBytes().toString(Charsets.UTF_8)
                    }
                    zis.closeEntry()
                    e = zis.nextEntry
                }
            }
            assertTrue(entries.contains("app/build.gradle.kts"))
            assertTrue(entries.contains("app/src/main/AndroidManifest.xml"))
            assertTrue(entries.contains("app/src/main/assets/www/index.html"))
            assertTrue(mainActivityContent.contains("NavigationBar"))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
