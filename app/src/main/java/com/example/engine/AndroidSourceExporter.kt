package com.example.engine

import com.example.data.model.ProjectEntity
import com.example.data.model.ScreenRotation
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Exports a complete, Android Studio-compatible Kotlin + Jetpack Compose + Material 3
 * source ("src") project ZIP for any HTML, PHP, or https:// URL project, including
 * the user's configured Native Bottom Navigation Bar and WebView settings.
 */
object AndroidSourceExporter {

    fun exportSourceZip(
        project: ProjectEntity,
        projectDir: File,
        buildsDir: File,
        iconPng: ByteArray,
        configJson: ByteArray
    ): File {
        val safeName = project.name.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifEmpty { "app" }
        val pkgPath = project.packageName.replace('.', '/')
        val dest = File(buildsDir, "${safeName}_src_v${project.versionName}_${System.currentTimeMillis()}.zip")

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            fun addText(path: String, text: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(text.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            fun addBytes(path: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(bytes)
                zos.closeEntry()
            }

            addText("settings.gradle.kts", settingsGradle(project.name))
            addText("build.gradle.kts", rootBuildGradle())
            addText("gradle.properties", "org.gradle.jvmargs=-Xmx2048m\nandroid.useAndroidX=true\n")
            addText("app/build.gradle.kts", appBuildGradle(project))
            addText("app/src/main/AndroidManifest.xml", manifestXml(project))
            addText("app/src/main/res/values/strings.xml", "<resources>\n    <string name=\"app_name\">${escapeXml(project.name)}</string>\n</resources>\n")
            addText("app/src/main/res/values/themes.xml", "<resources>\n    <style name=\"Theme.AppHost\" parent=\"android:Theme.Material.Light.NoActionBar\" />\n</resources>\n")
            addBytes("app/src/main/res/drawable/ic_launcher.png", iconPng)
            addBytes("app/src/main/assets/web2apk_config.json", configJson)
            addText("app/src/main/java/$pkgPath/MainActivity.kt", generateMainActivity(project))

            if (projectDir.exists()) {
                projectDir.walkTopDown().filter { it.isFile }.forEach { file ->
                    val rel = file.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                    addBytes("app/src/main/assets/www/$rel", file.readBytes())
                }
            }
        }

        dest.writeBytes(out.toByteArray())
        return dest
    }

    private fun settingsGradle(appName: String): String = """
        pluginManagement {
            repositories {
                google()
                mavenCentral()
                gradlePluginPortal()
            }
        }
        dependencyResolutionManagement {
            repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
            repositories {
                google()
                mavenCentral()
            }
        }
        rootProject.name = "${escapeKotlin(appName)}"
        include(":app")
    """.trimIndent() + "\n"

    private fun rootBuildGradle(): String = """
        plugins {
            id("com.android.application") version "8.7.2" apply false
            id("org.jetbrains.kotlin.android") version "2.0.21" apply false
            id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
        }
    """.trimIndent() + "\n"

    private fun appBuildGradle(project: ProjectEntity): String = """
        plugins {
            id("com.android.application")
            id("org.jetbrains.kotlin.android")
            id("org.jetbrains.kotlin.plugin.compose")
        }

        android {
            namespace = "${project.packageName}"
            compileSdk = 35

            defaultConfig {
                applicationId = "${project.packageName}"
                minSdk = 24
                targetSdk = 35
                versionCode = ${project.versionCode}
                versionName = "${escapeKotlin(project.versionName)}"
            }

            buildFeatures {
                compose = true
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            kotlinOptions {
                jvmTarget = "17"
            }
        }

        dependencies {
            implementation(platform("androidx.compose:compose-bom:2024.09.00"))
            implementation("androidx.activity:activity-compose:1.9.3")
            implementation("androidx.compose.material3:material3")
            implementation("androidx.compose.material:material-icons-extended")
            implementation("androidx.compose.ui:ui")
        }
    """.trimIndent() + "\n"

    private fun manifestXml(project: ProjectEntity): String {
        val orientationAttr = when (project.screenRotationEnum()) {
            ScreenRotation.PORTRAIT -> "android:screenOrientation=\"portrait\""
            ScreenRotation.LANDSCAPE -> "android:screenOrientation=\"landscape\""
            ScreenRotation.AUTO_ROTATE -> "android:screenOrientation=\"unspecified\""
        }
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <uses-permission android:name="android.permission.INTERNET" />
                <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

                <application
                    android:allowBackup="true"
                    android:icon="@drawable/ic_launcher"
                    android:label="@string/app_name"
                    android:usesCleartextTraffic="true"
                    android:theme="@style/Theme.AppHost">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true"
                        $orientationAttr>
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent() + "\n"
    }

    private fun generateMainActivity(project: ProjectEntity): String {
        val startUrl = if (project.isUrlProject && !project.offlineSnapshot && project.targetUrl.isNotBlank()) {
            project.targetUrl
        } else {
            "file:///android_asset/www/${project.homepage}"
        }
        val tabs = project.navTabs()
        val tabEntries = tabs.joinToString(",\n            ") { tab ->
            val resolvedTarget = tab.target.ifBlank { startUrl }
            "NavTab(\"${escapeKotlin(tab.label)}\", \"${escapeKotlin(tab.iconKey)}\", \"${escapeKotlin(resolvedTarget)}\")"
        }

        return """
            package ${project.packageName}

            import android.annotation.SuppressLint
            import android.content.Intent
            import android.net.Uri
            import android.os.Bundle
            import android.view.ViewGroup
            import android.webkit.WebChromeClient
            import android.webkit.WebResourceRequest
            import android.webkit.WebView
            import android.webkit.WebViewClient
            import androidx.activity.ComponentActivity
            import androidx.activity.compose.BackHandler
            import androidx.activity.compose.setContent
            import androidx.activity.enableEdgeToEdge
            import androidx.compose.foundation.layout.Box
            import androidx.compose.foundation.layout.Column
            import androidx.compose.foundation.layout.fillMaxSize
            import androidx.compose.foundation.layout.fillMaxWidth
            import androidx.compose.foundation.layout.padding
            import androidx.compose.material.icons.Icons
            import androidx.compose.material.icons.filled.Explore
            import androidx.compose.material.icons.filled.Home
            import androidx.compose.material.icons.filled.Info
            import androidx.compose.material.icons.filled.Refresh
            import androidx.compose.material.icons.filled.Share
            import androidx.compose.material.icons.filled.ShoppingBag
            import androidx.compose.material3.ExperimentalMaterial3Api
            import androidx.compose.material3.Icon
            import androidx.compose.material3.LinearProgressIndicator
            import androidx.compose.material3.MaterialTheme
            import androidx.compose.material3.NavigationBar
            import androidx.compose.material3.NavigationBarItem
            import androidx.compose.material3.Scaffold
            import androidx.compose.material3.Text
            import androidx.compose.material3.TopAppBar
            import androidx.compose.material3.TopAppBarDefaults
            import androidx.compose.runtime.Composable
            import androidx.compose.runtime.getValue
            import androidx.compose.runtime.mutableIntStateOf
            import androidx.compose.runtime.mutableStateOf
            import androidx.compose.runtime.remember
            import androidx.compose.runtime.setValue
            import androidx.compose.ui.Modifier
            import androidx.compose.ui.graphics.Color
            import androidx.compose.ui.platform.LocalContext
            import androidx.compose.ui.viewinterop.AndroidView

            data class NavTab(val label: String, val iconKey: String, val target: String)

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    enableEdgeToEdge()
                    setContent {
                        MaterialTheme {
                            HostedWebApp()
                        }
                    }
                }
            }

            @SuppressLint("SetJavaScriptEnabled")
            @OptIn(ExperimentalMaterial3Api::class)
            @Composable
            fun HostedWebApp() {
                val context = LocalContext.current
                val startUrl = "${escapeKotlin(startUrl)}"
                val showTitleBar = ${!(project.hideTitleBar || project.fullscreenMode)}
                val showNativeBottomBar = ${project.nativeBottomBar}
                val tabs = remember {
                    listOf(
                        $tabEntries
                    )
                }

                var selectedTab by remember { mutableIntStateOf(0) }
                var progress by remember { mutableIntStateOf(0) }
                var webView by remember { mutableStateOf<WebView?>(null) }

                BackHandler {
                    val wv = webView
                    if (wv != null && wv.canGoBack()) wv.goBack()
                }

                Scaffold(
                    topBar = {
                        if (showTitleBar) {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = Color(android.graphics.Color.parseColor("${project.titleBarColorHex}")),
                                    titleContentColor = Color.White
                                ),
                                title = { Text("${escapeKotlin(project.name)}") }
                            )
                        }
                    },
                    bottomBar = {
                        if (showNativeBottomBar && tabs.isNotEmpty()) {
                            NavigationBar {
                                tabs.forEachIndexed { idx, tab ->
                                    val icon = when (tab.iconKey) {
                                        "explore" -> Icons.Filled.Explore
                                        "shop" -> Icons.Filled.ShoppingBag
                                        "info" -> Icons.Filled.Info
                                        "refresh" -> Icons.Filled.Refresh
                                        "share" -> Icons.Filled.Share
                                        else -> Icons.Filled.Home
                                    }
                                    NavigationBarItem(
                                        selected = selectedTab == idx,
                                        onClick = {
                                            when (tab.target) {
                                                "action:refresh" -> webView?.reload()
                                                "action:share" -> {
                                                    val share = Intent(Intent.ACTION_SEND).apply {
                                                        type = "text/plain"
                                                        putExtra(Intent.EXTRA_TEXT, webView?.url ?: startUrl)
                                                    }
                                                    context.startActivity(Intent.createChooser(share, "Share"))
                                                }
                                                else -> {
                                                    selectedTab = idx
                                                    webView?.loadUrl(tab.target)
                                                }
                                            }
                                        },
                                        icon = { Icon(icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        if (${project.showLoadingUi} && progress in 1..99) {
                            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        settings.apply {
                                            javaScriptEnabled = ${project.enableJavaScript}
                                            domStorageEnabled = true
                                            allowFileAccess = true
                                            builtInZoomControls = ${project.allowZoom}
                                            displayZoomControls = false
                                            setSupportZoom(${project.allowZoom})
                                            mediaPlaybackRequiresUserGesture = ${!project.mediaAutoplay}
                                            if (${project.pcMode}) {
                                                userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36"
                                                useWideViewPort = true
                                                loadWithOverviewMode = true
                                            }
                                        }
                                        isLongClickable = ${project.allowLongPress}
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                progress = newProgress
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                                val u = request?.url ?: return false
                                                if (${project.externalLinksInBrowser} && u.scheme?.startsWith("http") == true && u.host != Uri.parse(startUrl).host) {
                                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, u))
                                                    return true
                                                }
                                                return false
                                            }
                                        }
                                        loadUrl(startUrl)
                                        webView = this
                                    }
                                }
                            )
                        }
                    }
                }
            }
        """.trimIndent() + "\n"
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun escapeKotlin(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")
}
