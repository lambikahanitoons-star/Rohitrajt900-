package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

enum class ApkifyAdPlacement {
    NATIVE_ASYNC,
    BANNER_300X250
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AdBannerSlot(
    placement: ApkifyAdPlacement,
    modifier: Modifier = Modifier
) {
    val htmlPayload = remember(placement) {
        when (placement) {
            ApkifyAdPlacement.NATIVE_ASYNC -> """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <style>
                    html, body {
                      margin: 0;
                      padding: 0;
                      background: transparent;
                      display: flex;
                      justify-content: center;
                      align-items: center;
                      min-height: 96px;
                      overflow: hidden;
                    }
                  </style>
                </head>
                <body>
                  <script async fetchpriority="high" data-cfasync="false" src="https://bicea.org/21/96e7d885ca54ead7545c571f9b79f3ac"></script>
                  <div id="container-96e7d885ca54ead7545c571f9b79f3ac"></div>
                </body>
                </html>
            """.trimIndent()

            ApkifyAdPlacement.BANNER_300X250 -> """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <style>
                    html, body {
                      margin: 0;
                      padding: 0;
                      background: transparent;
                      display: flex;
                      justify-content: center;
                      align-items: center;
                      width: 100%;
                      height: 250px;
                      overflow: hidden;
                    }
                  </style>
                </head>
                <body>
                  <script>
                    atOptions = {
                      'key' : '170055c6a8fe21f839b64245476a7a07',
                      'format' : 'iframe',
                      'height' : 250,
                      'width' : 300,
                      'params' : {}
                    };
                  </script>
                  <script data-cfasync="false" src="https://bicea.org/22/170055c6a8fe21f839b64245476a7a07"></script>
                </body>
                </html>
            """.trimIndent()
        }
    }

    val slotHeight = if (placement == ApkifyAdPlacement.BANNER_300X250) 254.dp else 108.dp

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = "Sponsored",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(slotHeight)
                    .clip(RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(slotHeight),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(AndroidColor.TRANSPARENT)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                loadWithOverviewMode = true
                                useWideViewPort = true
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url ?: return false
                                    if (url.host != "apkify.local") {
                                        runCatching {
                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, url))
                                        }
                                        return true
                                    }
                                    return false
                                }
                            }
                            loadDataWithBaseURL(
                                "https://apkify.local/",
                                htmlPayload,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    }
                )
            }
        }
    }
}
