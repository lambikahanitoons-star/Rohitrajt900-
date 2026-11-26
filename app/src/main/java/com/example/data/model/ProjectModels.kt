package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ExportFormat(val label: String, val shortLabel: String) {
    APK_ONLY("APK Only", "APK Only"),
    AAB_ONLY("AAB Only", "AAB Only"),
    APK_AND_AAB("APK + AAB", "APK + AAB")
}

enum class ScreenRotation(val label: String) {
    AUTO_ROTATE("Auto Rotate"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class ProjectTemplate(val title: String, val subtitle: String) {
    BASE_HTML("Base Template", "HTML / CSS / JS"),
    PHP_STARTER("PHP Web App", "PHP 8 + HTML + API"),
    IMAGE_GALLERY("Image Gallery", "Media showcase")
}

enum class ProjectFileType(val label: String) {
    HTML("HTML/JS"),
    PHP("PHP"),
    JS("HTML/JS"),
    CSS("HTML/JS"),
    IMAGE("Image"),
    MEDIA("Media"),
    PDF("PDF"),
    OTHER("File");

    companion object {
        fun fromFileName(name: String): ProjectFileType {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "html", "htm" -> HTML
                "php", "phtml" -> PHP
                "js", "mjs", "json" -> JS
                "css" -> CSS
                "png", "jpg", "jpeg", "webp", "gif", "svg" -> IMAGE
                "mp4", "webm", "mp3", "wav", "ogg", "m4a" -> MEDIA
                "pdf" -> PDF
                else -> OTHER
            }
        }
    }
}

data class NativeNavTabConfig(
    val label: String,
    val iconKey: String,
    val target: String
)

val DEFAULT_NAV_TABS = listOf(
    NativeNavTabConfig("Home", "home", ""),
    NativeNavTabConfig("Explore", "explore", ""),
    NativeNavTabConfig("Refresh", "refresh", "action:refresh"),
    NativeNavTabConfig("Share", "share", "action:share")
)

private fun escapeJsonStr(s: String): String =
    s.replace("\\", "\\\\").replace("\"", "\\\"")

fun serializeNavTabs(tabs: List<NativeNavTabConfig>): String {
    return tabs.joinToString(prefix = "[", postfix = "]", separator = ",") { tab ->
        """{"label":"${escapeJsonStr(tab.label)}","iconKey":"${escapeJsonStr(tab.iconKey)}","target":"${escapeJsonStr(tab.target)}"}"""
    }
}

fun parseNavTabs(json: String): List<NativeNavTabConfig> {
    if (json.isBlank()) return DEFAULT_NAV_TABS
    val objRegex = Regex("""\{[^{}]*\}""")
    val fieldRegex = Regex(""""(label|iconKey|target)"\s*:\s*"((?:\\.|[^"\\])*)"""")
    val list = objRegex.findAll(json).map { match ->
        val map = mutableMapOf<String, String>()
        fieldRegex.findAll(match.value).forEach { f ->
            map[f.groupValues[1]] = f.groupValues[2]
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }
        NativeNavTabConfig(
            label = map["label"] ?: "Tab",
            iconKey = map["iconKey"] ?: "home",
            target = map["target"] ?: ""
        )
    }.toList()
    return list.ifEmpty { DEFAULT_NAV_TABS }
}

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val packageName: String,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val iconColorHex: String = "#E11D48",
    val customIconPath: String? = null,
    val homepage: String = "index.html",
    val targetUrl: String = "",
    val isUrlProject: Boolean = false,
    val offlineSnapshot: Boolean = false,
    val titleBarColorHex: String = "#3F51B5",
    val screenRotation: String = ScreenRotation.AUTO_ROTATE.name,
    val exportFormat: String = ExportFormat.APK_AND_AAB.name,
    val fullscreenMode: Boolean = false,
    val hideTitleBar: Boolean = false,
    val allowLongPress: Boolean = true,
    val showLoadingUi: Boolean = true,
    val allowZoom: Boolean = true,
    val pcMode: Boolean = false,
    val mediaAutoplay: Boolean = false,
    val swipeToRefresh: Boolean = true,
    val externalLinksInBrowser: Boolean = true,
    val enableJavaScript: Boolean = true,
    val enablePhpRuntime: Boolean = true,
    val nativeBottomBar: Boolean = false,
    val bottomBarTabsJson: String = serializeNavTabs(DEFAULT_NAV_TABS),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun screenRotationEnum(): ScreenRotation =
        runCatching { ScreenRotation.valueOf(screenRotation) }.getOrDefault(ScreenRotation.AUTO_ROTATE)

    fun exportFormatEnum(): ExportFormat =
        runCatching { ExportFormat.valueOf(exportFormat) }.getOrDefault(ExportFormat.APK_AND_AAB)

    fun navTabs(): List<NativeNavTabConfig> = parseNavTabs(bottomBarTabsJson)
}

@Entity(tableName = "builds")
data class BuildRecordEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val iconColorHex: String,
    val customIconPath: String?,
    val formatLabel: String,
    val apkPath: String?,
    val apkSizeBytes: Long,
    val aabPath: String?,
    val aabSizeBytes: Long,
    val sha256Fingerprint: String,
    val srcZipPath: String? = null,
    val srcZipSizeBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

data class ProjectFileItem(
    val name: String,
    val relativePath: String,
    val absolutePath: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val type: ProjectFileType,
    val isEntrypoint: Boolean
) {
    val isTextEditable: Boolean
        get() = type == ProjectFileType.HTML ||
            type == ProjectFileType.PHP ||
            type == ProjectFileType.JS ||
            type == ProjectFileType.CSS ||
            name.endsWith(".txt", ignoreCase = true) ||
            name.endsWith(".xml", ignoreCase = true) ||
            name.endsWith(".svg", ignoreCase = true)
}

fun sanitizePackageSegment(raw: String): String {
    val cleaned = raw.lowercase().replace(Regex("[^a-z0-9]"), "")
    return when {
        cleaned.isEmpty() -> "webapp"
        cleaned.first().isDigit() -> "app$cleaned"
        else -> cleaned
    }
}

fun generatePackageName(appName: String): String {
    val segment = sanitizePackageSegment(appName)
    return "com.mycompany.$segment"
}
