package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.ProjectEntity
import com.example.data.model.ScreenRotation
import com.example.engine.PhpEngine
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLDecoder

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebPreviewScreen(
    project: ProjectEntity?,
    projectDir: File?,
    directUrl: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity

    var progress by remember { mutableIntStateOf(0) }
    var pageTitle by remember { mutableStateOf(project?.name ?: "Live Preview") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val sessionStore = remember(project?.id) { mutableMapOf<String, Any?>() }
    val phpEngine = remember(projectDir, sessionStore) {
        projectDir?.let { PhpEngine(it, sessionStore) }
    }

    // Apply requested screen rotation temporarily during preview
    DisposableEffect(project?.screenRotation) {
        val prev = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = when (project?.screenRotationEnum()) {
            ScreenRotation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ScreenRotation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = prev
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onBack()
        }
    }

    val barColor = remember(project?.titleBarColorHex) {
        runCatching {
            Color(android.graphics.Color.parseColor(project?.titleBarColorHex ?: "#3F51B5"))
        }.getOrDefault(Color(0xFF3F51B5))
    }

    val showTopBar = !(project?.hideTitleBar == true || project?.fullscreenMode == true)
    val navTabs = remember(project?.bottomBarTabsJson) { project?.navTabs().orEmpty() }
    var selectedNavTab by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            if (showTopBar) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = barColor,
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close Preview")
                        }
                    },
                    title = {
                        Text(
                            text = pageTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reload")
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (project?.nativeBottomBar == true && navTabs.isNotEmpty()) {
                NavigationBar {
                    navTabs.forEachIndexed { idx, tab ->
                        NavigationBarItem(
                            selected = selectedNavTab == idx,
                            onClick = {
                                when (tab.target) {
                                    "action:refresh" -> webViewRef?.reload()
                                    "action:share" -> {
                                        val currentUrl = webViewRef?.url ?: project.targetUrl
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, currentUrl)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Share"))
                                    }
                                    else -> {
                                        selectedNavTab = idx
                                        val dest = tab.target.ifBlank {
                                            project.targetUrl.ifBlank { "https://app.local/${project.homepage}" }
                                        }
                                        webViewRef?.loadUrl(dest)
                                    }
                                }
                            },
                            icon = { Icon(iconForTabKey(tab.iconKey), contentDescription = tab.label) },
                            label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if ((project?.showLoadingUi != false) && progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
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
                                javaScriptEnabled = project?.enableJavaScript ?: true
                                domStorageEnabled = true
                                allowFileAccess = true
                                builtInZoomControls = project?.allowZoom ?: true
                                displayZoomControls = false
                                setSupportZoom(project?.allowZoom ?: true)
                                mediaPlaybackRequiresUserGesture = !(project?.mediaAutoplay ?: false)
                                if (project?.pcMode == true) {
                                    userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36"
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                }
                            }
                            isLongClickable = project?.allowLongPress ?: true
                            setOnLongClickListener { !(project?.allowLongPress ?: true) }

                            // JS bridge so HTML <form method="POST"> submits work seamlessly with PhpEngine
                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun submitPost(actionPath: String, encodedBody: String) {
                                        val engine = phpEngine ?: return
                                        val root = projectDir ?: return
                                        val cleanRel = actionPath.removePrefix("https://app.local/").trimStart('/')
                                            .substringBefore('?')
                                            .ifEmpty { project?.homepage ?: "index.php" }
                                        val targetFile = File(root, cleanRel)
                                        val postMap = parseFormEncoded(encodedBody)
                                        val res = engine.execute(
                                            entryFile = targetFile,
                                            method = "POST",
                                            requestUri = "/$cleanRel",
                                            postParams = postMap
                                        )
                                        post {
                                            loadDataWithBaseURL(
                                                "https://app.local/$cleanRel",
                                                res.body,
                                                "text/html",
                                                "UTF-8",
                                                null
                                            )
                                        }
                                    }
                                },
                                "Web2ApkPostBridge"
                            )

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) pageTitle = title
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val url = request?.url ?: return null
                                    if (url.host == "app.local" && projectDir != null) {
                                        val rel = (url.path ?: "/").trimStart('/')
                                            .ifEmpty { project?.homepage ?: "index.html" }
                                        val file = File(projectDir, rel).canonicalFile
                                        if (!file.path.startsWith(projectDir.canonicalPath) || !file.exists()) {
                                            return WebResourceResponse(
                                                "text/html",
                                                "UTF-8",
                                                404,
                                                "Not Found",
                                                emptyMap(),
                                                ByteArrayInputStream("<h1>404 Not Found</h1>".toByteArray())
                                            )
                                        }
                                        val isPhp = file.extension.equals("php", ignoreCase = true) ||
                                            (project?.enablePhpRuntime != false && file.readText().contains("<?php", ignoreCase = true))
                                        if (isPhp && phpEngine != null) {
                                            val queryMap = url.queryParameterNames.associateWith {
                                                url.getQueryParameter(it).orEmpty()
                                            }
                                            val result = phpEngine.execute(
                                                entryFile = file,
                                                method = request.method ?: "GET",
                                                requestUri = url.path ?: "/$rel",
                                                getParams = queryMap
                                            )
                                            val mime = result.contentType.substringBefore(';').trim()
                                            return WebResourceResponse(
                                                mime,
                                                "UTF-8",
                                                result.statusCode,
                                                "OK",
                                                result.headers,
                                                ByteArrayInputStream(result.body.toByteArray())
                                            )
                                        }
                                        val mime = guessMimeType(file.name)
                                        return WebResourceResponse(
                                            mime,
                                            if (mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")) "UTF-8" else null,
                                            file.inputStream()
                                        )
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url ?: return false
                                    if (url.host == "app.local") return false
                                    if (project?.externalLinksInBrowser == true && directUrl == null) {
                                        runCatching {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, url))
                                        }
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    // Hook HTML POST forms so they execute through PhpEngine
                                    view?.evaluateJavascript(
                                        """
                                        (function(){
                                          document.querySelectorAll('form').forEach(function(f){
                                            if((f.getAttribute('method')||'get').toLowerCase()==='post' && !f.dataset.w2a){
                                              f.dataset.w2a='1';
                                              f.addEventListener('submit', function(e){
                                                e.preventDefault();
                                                var params = new URLSearchParams(new FormData(f)).toString();
                                                var action = f.getAttribute('action') || window.location.pathname;
                                                Web2ApkPostBridge.submitPost(action, params);
                                              });
                                            }
                                          });
                                        })();
                                        """.trimIndent(),
                                        null
                                    )
                                }
                            }

                            val startUrl = when {
                                !directUrl.isNullOrBlank() -> {
                                    val trimmed = directUrl.trim()
                                    if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed
                                    else "https://$trimmed"
                                }
                                project?.isUrlProject == true && !project.offlineSnapshot && project.targetUrl.isNotBlank() ->
                                    project.targetUrl
                                else -> "https://app.local/${project?.homepage ?: "index.html"}"
                            }
                            loadUrl(startUrl)
                            webViewRef = this
                        }
                    }
                )
            }
        }
    }
}

private fun parseFormEncoded(body: String): Map<String, String> {
    if (body.isBlank()) return emptyMap()
    return body.split("&").mapNotNull { pair ->
        val idx = pair.indexOf('=')
        if (idx <= 0) null
        else {
            val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
            val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            k to v
        }
    }.toMap()
}

private fun guessMimeType(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "pdf" -> "application/pdf"
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}
