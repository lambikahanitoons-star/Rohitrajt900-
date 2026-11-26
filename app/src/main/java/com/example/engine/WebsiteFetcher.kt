package com.example.engine

import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class UrlCheckResult(
    val normalizedUrl: String,
    val reachable: Boolean,
    val statusCode: Int,
    val title: String,
    val contentType: String,
    val latencyMs: Long,
    val errorMessage: String? = null
)

class WebsiteFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    suspend fun checkUrl(rawUrl: String): UrlCheckResult = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Web2APK-Checker/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - start
                val body = resp.body?.string().orEmpty().take(32_768)
                val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(body)
                val title = titleMatch?.groupValues?.getOrNull(1)?.trim()?.replace(Regex("\\s+"), " ")
                    ?: url
                UrlCheckResult(
                    normalizedUrl = resp.request.url.toString(),
                    reachable = resp.isSuccessful,
                    statusCode = resp.code,
                    title = title,
                    contentType = resp.header("Content-Type") ?: "text/html",
                    latencyMs = elapsed
                )
            }
        } catch (e: Throwable) {
            UrlCheckResult(
                normalizedUrl = url,
                reachable = false,
                statusCode = 0,
                title = url,
                contentType = "",
                latencyMs = System.currentTimeMillis() - start,
                errorMessage = e.message ?: "Connection failed"
            )
        }
    }

    /**
     * Captures an offline HTML snapshot of the target URL into projectDir/index.html,
     * injecting <base href="..."> so relative assets resolve cleanly when online or offline.
     */
    suspend fun captureOfflineSnapshot(rawUrl: String, projectDir: File): Result<Int> = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} while capturing $url")
                }
                val html = resp.body?.string() ?: throw IllegalStateException("Empty response body")
                val finalUrl = resp.request.url.toString()
                val withBase = if (html.contains("<base", ignoreCase = true)) {
                    html
                } else if (html.contains("<head>", ignoreCase = true)) {
                    html.replaceFirst(Regex("<head>", RegexOption.IGNORE_CASE), "<head>\n<base href=\"$finalUrl\" />")
                } else {
                    "<head><base href=\"$finalUrl\" /></head>\n$html"
                }
                if (!projectDir.exists()) projectDir.mkdirs()
                File(projectDir, "index.html").writeText(withBase)
                withBase.toByteArray().size
            }
        }
    }
}
