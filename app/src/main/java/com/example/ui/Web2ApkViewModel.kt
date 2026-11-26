package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.Web2ApkDatabase
import com.example.data.model.BuildRecordEntity
import com.example.data.model.DEFAULT_NAV_TABS
import com.example.data.model.ExportFormat
import com.example.data.model.NativeNavTabConfig
import com.example.data.model.ProjectEntity
import com.example.data.model.ProjectFileItem
import com.example.data.model.ProjectTemplate
import com.example.data.model.generatePackageName
import com.example.data.model.serializeNavTabs
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SettingsPreferences
import com.example.data.repository.ProjectFileStorage
import com.example.engine.ApkAabPackager
import com.example.engine.PackageInspectionReport
import com.example.engine.PackageInspector
import com.example.engine.SigningKeyInfo
import com.example.engine.SigningKeyManager
import com.example.engine.UrlCheckResult
import com.example.engine.WebsiteFetcher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UrlCheckUiState {
    data object Idle : UrlCheckUiState
    data object Checking : UrlCheckUiState
    data class Result(val info: UrlCheckResult) : UrlCheckUiState
}

sealed interface BuildUiState {
    data object Idle : BuildUiState
    data class Building(val status: String) : BuildUiState
    data class Success(val record: BuildRecordEntity) : BuildUiState
    data class Error(val message: String) : BuildUiState
}

sealed interface InspectionUiState {
    data object Empty : InspectionUiState
    data object Loading : InspectionUiState
    data class Loaded(val report: PackageInspectionReport) : InspectionUiState
    data class Error(val message: String) : InspectionUiState
}

class Web2ApkViewModel(application: Application) : AndroidViewModel(application) {

    private val db = Web2ApkDatabase.getInstance(application)
    private val projectDao = db.projectDao()
    private val buildDao = db.buildRecordDao()
    private val prefs = SettingsPreferences(application)
    val fileStorage = ProjectFileStorage(application)
    private val signingKeyManager = SigningKeyManager(application)
    private val packager = ApkAabPackager(application, signingKeyManager)
    private val inspector = PackageInspector(application)
    private val websiteFetcher = WebsiteFetcher()

    val projects: StateFlow<List<ProjectEntity>> = projectDao.observeAllProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val builds: StateFlow<List<BuildRecordEntity>> = buildDao.observeAllBuilds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _signingKeyInfo = MutableStateFlow<SigningKeyInfo?>(null)
    val signingKeyInfo: StateFlow<SigningKeyInfo?> = _signingKeyInfo.asStateFlow()

    private val _activeProject = MutableStateFlow<ProjectEntity?>(null)
    val activeProject: StateFlow<ProjectEntity?> = _activeProject.asStateFlow()

    private val _activeFiles = MutableStateFlow<List<ProjectFileItem>>(emptyList())
    val activeFiles: StateFlow<List<ProjectFileItem>> = _activeFiles.asStateFlow()

    private val _urlCheckState = MutableStateFlow<UrlCheckUiState>(UrlCheckUiState.Idle)
    val urlCheckState: StateFlow<UrlCheckUiState> = _urlCheckState.asStateFlow()

    private val _buildState = MutableStateFlow<BuildUiState>(BuildUiState.Idle)
    val buildState: StateFlow<BuildUiState> = _buildState.asStateFlow()

    private val _inspectionState = MutableStateFlow<InspectionUiState>(InspectionUiState.Empty)
    val inspectionState: StateFlow<InspectionUiState> = _inspectionState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        viewModelScope.launch {
            _signingKeyInfo.value = signingKeyManager.getOrCreateKeyInfo()
            seedInitialProjectIfEmpty()
        }
    }

    private suspend fun seedInitialProjectIfEmpty() {
        val current = projectDao.observeAllProjects().first()
        if (current.isEmpty()) {
            val id = UUID.randomUUID().toString()
            val entry = fileStorage.populateTemplate(id, "StarterPHP", ProjectTemplate.PHP_STARTER)
            projectDao.insertProject(
                ProjectEntity(
                    id = id,
                    name = "StarterPHP",
                    packageName = generatePackageName("StarterPHP"),
                    homepage = entry,
                    iconColorHex = "#E11D48"
                )
            )
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun showBanner(msg: String) {
        _statusBanner.value = msg
    }

    fun selectProject(projectId: String) {
        viewModelScope.launch {
            val project = projectDao.getProjectById(projectId) ?: return@launch
            _activeProject.value = project
            refreshActiveFiles(project)
        }
    }

    private suspend fun refreshActiveFiles(project: ProjectEntity) {
        _activeFiles.value = fileStorage.listFiles(project.id, project.homepage)
    }

    fun createProject(
        rawName: String,
        template: ProjectTemplate,
        iconColorHex: String,
        importedUris: List<Uri>,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val name = rawName.trim().ifEmpty { "MyWebsite" }
            val id = UUID.randomUUID().toString()
            val defaultEntry = fileStorage.populateTemplate(id, name, template)
            var entry = defaultEntry
            if (importedUris.isNotEmpty()) {
                fileStorage.importUriList(id, importedUris)
                val files = fileStorage.listFiles(id, defaultEntry)
                entry = files.firstOrNull {
                    it.name.equals("index.php", true) || it.name.equals("index.html", true)
                }?.relativePath ?: files.firstOrNull()?.relativePath ?: defaultEntry
            }
            val currentFormat = settings.value.defaultExportFormat
            val entity = ProjectEntity(
                id = id,
                name = name,
                packageName = generatePackageName(name),
                iconColorHex = iconColorHex,
                homepage = entry,
                exportFormat = currentFormat.name,
                enablePhpRuntime = true
            )
            projectDao.insertProject(entity)
            _activeProject.value = entity
            refreshActiveFiles(entity)
            onCreated(id)
        }
    }

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch {
            projectDao.deleteProjectById(project.id)
            fileStorage.deleteProjectFolder(project.id)
            if (_activeProject.value?.id == project.id) {
                _activeProject.value = null
                _activeFiles.value = emptyList()
            }
            showBanner("Deleted project \"${project.name}\"")
        }
    }

    fun createOrUpdateFile(projectId: String, relativePath: String, content: String) {
        viewModelScope.launch {
            fileStorage.writeTextFile(projectId, relativePath, content)
            val proj = projectDao.getProjectById(projectId)
            if (proj != null) {
                val updated = proj.copy(updatedAt = System.currentTimeMillis())
                projectDao.updateProject(updated)
                if (_activeProject.value?.id == projectId) {
                    _activeProject.value = updated
                    refreshActiveFiles(updated)
                }
            }
            showBanner("Saved $relativePath")
        }
    }

    fun deleteFile(projectId: String, relativePath: String) {
        viewModelScope.launch {
            fileStorage.deleteFile(projectId, relativePath)
            val proj = projectDao.getProjectById(projectId)
            if (proj != null) {
                refreshActiveFiles(proj)
            }
            showBanner("Removed $relativePath")
        }
    }

    fun setEntrypoint(projectId: String, relativePath: String) {
        viewModelScope.launch {
            val proj = projectDao.getProjectById(projectId) ?: return@launch
            val updated = proj.copy(homepage = relativePath, updatedAt = System.currentTimeMillis())
            projectDao.updateProject(updated)
            _activeProject.value = updated
            refreshActiveFiles(updated)
            showBanner("Homepage set to $relativePath")
        }
    }

    fun importFiles(projectId: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val count = fileStorage.importUriList(projectId, uris)
            val proj = projectDao.getProjectById(projectId) ?: return@launch
            refreshActiveFiles(proj)
            showBanner("Imported $count file(s)")
        }
    }

    fun setCustomIcon(projectId: String, uri: Uri) {
        viewModelScope.launch {
            val savedPath = fileStorage.saveCustomIcon(projectId, uri)
            val proj = projectDao.getProjectById(projectId) ?: return@launch
            val updated = proj.copy(customIconPath = savedPath, updatedAt = System.currentTimeMillis())
            projectDao.updateProject(updated)
            _activeProject.value = updated
            showBanner("Custom app icon updated")
        }
    }

    fun updateProjectConfig(updated: ProjectEntity) {
        viewModelScope.launch {
            val stamped = updated.copy(updatedAt = System.currentTimeMillis())
            projectDao.updateProject(stamped)
            _activeProject.value = stamped
        }
    }

    fun checkWebsiteUrl(rawUrl: String) {
        viewModelScope.launch {
            _urlCheckState.value = UrlCheckUiState.Checking
            val result = websiteFetcher.checkUrl(rawUrl)
            _urlCheckState.value = UrlCheckUiState.Result(result)
        }
    }

    fun buildWebsiteUrl(
        rawUrl: String,
        offlineSnapshot: Boolean,
        customAppName: String = "",
        nativeBottomBar: Boolean = false,
        bottomBarTabs: List<NativeNavTabConfig> = DEFAULT_NAV_TABS,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val normalized = websiteFetcher.normalizeUrl(rawUrl)
            val derivedHost = runCatching { Uri.parse(normalized).host ?: "WebApp" }
                .getOrDefault("WebApp")
                .removePrefix("www.")
                .substringBefore('.')
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "WebApp" }
            val hostName = customAppName.trim().ifEmpty { derivedHost }

            val id = UUID.randomUUID().toString()
            val dir = fileStorage.projectDir(id)
            _buildState.value = BuildUiState.Building(
                if (offlineSnapshot) "Capturing offline snapshot from $normalized..." else "Preparing URL wrapper..."
            )

            if (offlineSnapshot) {
                val snap = websiteFetcher.captureOfflineSnapshot(normalized, dir)
                if (snap.isFailure) {
                    _buildState.value = BuildUiState.Error(
                        snap.exceptionOrNull()?.message ?: "Failed to capture offline snapshot"
                    )
                    return@launch
                }
            } else {
                File(dir, "index.html").writeText(
                    """
                    <!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                    <meta http-equiv="refresh" content="0;url=$normalized">
                    <title>$hostName</title></head><body><p>Loading $normalized...</p></body></html>
                    """.trimIndent()
                )
            }

            val resolvedTabs = bottomBarTabs.map { tab ->
                if (tab.target.isBlank() && !tab.target.startsWith("action:")) {
                    tab.copy(target = normalized)
                } else tab
            }

            val format = settings.value.defaultExportFormat
            val project = ProjectEntity(
                id = id,
                name = hostName,
                packageName = generatePackageName(hostName),
                homepage = "index.html",
                targetUrl = normalized,
                isUrlProject = true,
                offlineSnapshot = offlineSnapshot,
                exportFormat = format.name,
                nativeBottomBar = nativeBottomBar,
                bottomBarTabsJson = serializeNavTabs(resolvedTabs)
            )
            projectDao.insertProject(project)
            _activeProject.value = project
            runPackager(project, format, onSuccess)
        }
    }

    fun prepareUrlPreviewProject(
        rawUrl: String,
        customAppName: String,
        nativeBottomBar: Boolean,
        bottomBarTabs: List<NativeNavTabConfig>
    ): ProjectEntity {
        val normalized = websiteFetcher.normalizeUrl(rawUrl)
        val hostName = customAppName.trim().ifEmpty {
            runCatching { Uri.parse(normalized).host ?: "WebApp" }
                .getOrDefault("WebApp")
                .removePrefix("www.")
                .substringBefore('.')
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "WebApp" }
        }
        val resolvedTabs = bottomBarTabs.map { tab ->
            if (tab.target.isBlank()) tab.copy(target = normalized) else tab
        }
        val previewProj = ProjectEntity(
            id = "preview_url_temp",
            name = hostName,
            packageName = generatePackageName(hostName),
            targetUrl = normalized,
            isUrlProject = true,
            offlineSnapshot = false,
            nativeBottomBar = nativeBottomBar,
            bottomBarTabsJson = serializeNavTabs(resolvedTabs)
        )
        _activeProject.value = previewProj
        return previewProj
    }

    fun buildProject(project: ProjectEntity, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val stamped = project.copy(updatedAt = System.currentTimeMillis())
            projectDao.updateProject(stamped)
            _activeProject.value = stamped
            runPackager(stamped, stamped.exportFormatEnum(), onSuccess)
        }
    }

    private suspend fun runPackager(
        project: ProjectEntity,
        format: ExportFormat,
        onSuccess: () -> Unit
    ) {
        _buildState.value = BuildUiState.Building("Initializing build...")
        try {
            val result = packager.buildPackages(
                project = project,
                projectDir = fileStorage.projectDir(project.id),
                buildsDir = fileStorage.buildsDir(),
                format = format,
                onProgress = { msg -> _buildState.value = BuildUiState.Building(msg) }
            )
            val record = BuildRecordEntity(
                id = UUID.randomUUID().toString(),
                projectId = project.id,
                appName = project.name,
                packageName = project.packageName,
                versionName = project.versionName,
                versionCode = project.versionCode,
                iconColorHex = project.iconColorHex,
                customIconPath = project.customIconPath,
                formatLabel = format.label,
                apkPath = result.apkFile?.absolutePath,
                apkSizeBytes = result.apkFile?.length() ?: 0L,
                aabPath = result.aabFile?.absolutePath,
                aabSizeBytes = result.aabFile?.length() ?: 0L,
                sha256Fingerprint = result.sha256Fingerprint,
                srcZipPath = result.srcZipFile?.absolutePath,
                srcZipSizeBytes = result.srcZipFile?.length() ?: 0L
            )
            buildDao.insertBuild(record)
            _buildState.value = BuildUiState.Success(record)
            onSuccess()
        } catch (e: Throwable) {
            _buildState.value = BuildUiState.Error(e.message ?: "Build failed")
        }
    }

    fun resetBuildState() {
        _buildState.value = BuildUiState.Idle
    }

    fun deleteBuild(record: BuildRecordEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                record.apkPath?.let { File(it).delete() }
                record.aabPath?.let { File(it).delete() }
                record.srcZipPath?.let { File(it).delete() }
            }
            buildDao.deleteBuildById(record.id)
            showBanner("Deleted build ${record.appName}")
        }
    }

    fun exportBuildFileToUri(sourcePath: String, destUri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val src = File(sourcePath)
                    getApplication<Application>().contentResolver.openOutputStream(destUri)?.use { out ->
                        src.inputStream().use { it.copyTo(out) }
                    }
                    true
                }.getOrDefault(false)
            }
            showBanner(if (ok) "Saved package file successfully" else "Failed to export file")
        }
    }

    fun createShareIntent(filePath: String, mimeType: String): Intent? {
        val file = File(filePath)
        if (!file.exists()) return null
        val app = getApplication<Application>()
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun inspectBuildFile(filePath: String) {
        viewModelScope.launch {
            _inspectionState.value = InspectionUiState.Loading
            try {
                val report = inspector.inspectFile(File(filePath))
                _inspectionState.value = InspectionUiState.Loaded(report)
            } catch (e: Throwable) {
                _inspectionState.value = InspectionUiState.Error(e.message ?: "Failed to inspect package")
            }
        }
    }

    fun inspectUri(uri: Uri) {
        viewModelScope.launch {
            _inspectionState.value = InspectionUiState.Loading
            try {
                val report = inspector.inspectUri(uri)
                _inspectionState.value = InspectionUiState.Loaded(report)
            } catch (e: Throwable) {
                _inspectionState.value = InspectionUiState.Error(e.message ?: "Unable to parse APK/AAB")
            }
        }
    }

    fun rotateSigningKey() {
        viewModelScope.launch {
            val rotated = signingKeyManager.rotateKey()
            _signingKeyInfo.value = rotated
            showBanner("RSA-2048 signing key rotated")
        }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { prefs.setDarkMode(enabled) }
    }

    fun setDefaultExportFormat(format: ExportFormat) {
        viewModelScope.launch { prefs.setDefaultExportFormat(format) }
    }

    fun clearCache() {
        viewModelScope.launch {
            val freed = fileStorage.clearAppCache()
            showBanner("Cleared ${formatBytes(freed)} of cache & temp files")
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.2f MB", mb)
}
