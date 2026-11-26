package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.BuildUiState
import com.example.ui.Web2ApkViewModel
import com.example.ui.screens.BuildsScreen
import com.example.ui.screens.CodeEditorScreen
import com.example.ui.screens.CreateProjectDialog
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InspectorScreen
import com.example.ui.screens.PublishScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.UrlToAppScreen
import com.example.ui.screens.WebPreviewScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.Web2ApkTheme
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.coroutines.launch

const val ROUTE_HOME = "home"
const val ROUTE_URL_TO_APP = "url_to_app"
const val ROUTE_BUILDS = "builds"
const val ROUTE_INSPECTOR = "inspector"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_WORKSPACE = "workspace/{projectId}"
const val ROUTE_PUBLISH = "publish/{projectId}"
const val ROUTE_EDITOR = "editor/{projectId}/{filePath}"
const val ROUTE_PREVIEW = "preview"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Web2ApkApp()
        }
    }
}

@Composable
fun Web2ApkApp(vm: Web2ApkViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val builds by vm.builds.collectAsStateWithLifecycle()
    val signingKeyInfo by vm.signingKeyInfo.collectAsStateWithLifecycle()
    val activeProject by vm.activeProject.collectAsStateWithLifecycle()
    val activeFiles by vm.activeFiles.collectAsStateWithLifecycle()
    val urlCheckState by vm.urlCheckState.collectAsStateWithLifecycle()
    val buildState by vm.buildState.collectAsStateWithLifecycle()
    val inspectionState by vm.inspectionState.collectAsStateWithLifecycle()
    val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var showCreateDialog by remember { mutableStateOf(false) }
    var previewDirectUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearBanner()
        }
    }

    val isTopLevelTab = currentRoute in setOf(ROUTE_HOME, ROUTE_URL_TO_APP, ROUTE_BUILDS, ROUTE_INSPECTOR)

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Web2ApkTheme(darkTheme = settings.darkMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 840.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.navigationBars,
                bottomBar = {
                    if (isTopLevelTab && !useRail) {
                        NavigationBar {
                            NavigationBarItem(
                                selected = currentRoute == ROUTE_HOME,
                                onClick = { navigateTopTab(ROUTE_HOME) },
                                icon = {
                                    Icon(
                                        if (currentRoute == ROUTE_HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                        contentDescription = "Home"
                                    )
                                },
                                label = { Text("Home") },
                                modifier = Modifier.testTag("nav_home")
                            )
                            NavigationBarItem(
                                selected = currentRoute == ROUTE_URL_TO_APP,
                                onClick = { navigateTopTab(ROUTE_URL_TO_APP) },
                                icon = {
                                    Icon(
                                        if (currentRoute == ROUTE_URL_TO_APP) Icons.Filled.Language else Icons.Outlined.Language,
                                        contentDescription = "URL to App"
                                    )
                                },
                                label = { Text("URL to App", maxLines = 1) },
                                modifier = Modifier.testTag("nav_url_to_app")
                            )
                            NavigationBarItem(
                                selected = currentRoute == ROUTE_BUILDS,
                                onClick = { navigateTopTab(ROUTE_BUILDS) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (builds.isNotEmpty()) {
                                                Badge { Text(builds.size.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            if (currentRoute == ROUTE_BUILDS) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2,
                                            contentDescription = "Builds"
                                        )
                                    }
                                },
                                label = { Text("Builds") },
                                modifier = Modifier.testTag("nav_builds")
                            )
                            NavigationBarItem(
                                selected = currentRoute == ROUTE_INSPECTOR,
                                onClick = { navigateTopTab(ROUTE_INSPECTOR) },
                                icon = {
                                    Icon(
                                        if (currentRoute == ROUTE_INSPECTOR) Icons.Filled.Shield else Icons.Outlined.Shield,
                                        contentDescription = "Inspector"
                                    )
                                },
                                label = { Text("Inspector") },
                                modifier = Modifier.testTag("nav_inspector")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isTopLevelTab && useRail) {
                        NavigationRail {
                            NavigationRailItem(
                                selected = currentRoute == ROUTE_HOME,
                                onClick = { navigateTopTab(ROUTE_HOME) },
                                icon = {
                                    Icon(
                                        if (currentRoute == ROUTE_HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                        contentDescription = "Home"
                                    )
                                },
                                label = { Text("Home") }
                            )
                            NavigationRailItem(
                                selected = currentRoute == ROUTE_URL_TO_APP,
                                onClick = { navigateTopTab(ROUTE_URL_TO_APP) },
                                icon = {
                                    Icon(
                                        if (currentRoute == ROUTE_URL_TO_APP) Icons.Filled.Language else Icons.Outlined.Language,
                                        contentDescription = "URL to App"
                                    )
                                },
                                label = { Text("URL to App") }
                            )
                            NavigationRailItem(
                                selected = currentRoute == ROUTE_BUILDS,
                                onClick = { navigateTopTab(ROUTE_BUILDS) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (builds.isNotEmpty()) {
                                                Badge { Text(builds.size.toString()) }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            if (currentRoute == ROUTE_BUILDS) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2,
                                            contentDescription = "Builds"
                                        )
                                    }
                                },
                                label = { Text("Builds") }
                            )
                            NavigationRailItem(
                                selected = currentRoute == ROUTE_INSPECTOR,
                                onClick = { navigateTopTab(ROUTE_INSPECTOR) },
                                icon = {
                                    Icon(
                                        if (currentRoute == ROUTE_INSPECTOR) Icons.Filled.Shield else Icons.Outlined.Shield,
                                        contentDescription = "Inspector"
                                    )
                                },
                                label = { Text("Inspector") }
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_HOME,
                            enterTransition = {
                                fadeIn(animationSpec = tween(240)) +
                                    slideInHorizontally(initialOffsetX = { it / 12 }, animationSpec = tween(240)) +
                                    scaleIn(initialScale = 0.98f, animationSpec = tween(240))
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(180)) +
                                    slideOutHorizontally(targetOffsetX = { -it / 14 }, animationSpec = tween(180))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(220)) +
                                    slideInHorizontally(initialOffsetX = { -it / 12 }, animationSpec = tween(220))
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(180)) +
                                    slideOutHorizontally(targetOffsetX = { it / 12 }, animationSpec = tween(180))
                            }
                        ) {
                            composable(ROUTE_HOME) {
                                HomeScreen(
                                    projects = projects,
                                    urlCheckState = urlCheckState,
                                    onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                    onOpenCreateProject = { showCreateDialog = true },
                                    onCheckUrl = { url -> vm.checkWebsiteUrl(url) },
                                    onPreviewUrl = { url ->
                                        previewDirectUrl = url
                                        navController.navigate(ROUTE_PREVIEW)
                                    },
                                    onBuildUrl = { url, offline ->
                                        vm.buildWebsiteUrl(url, offline) {
                                            vm.resetBuildState()
                                            navigateTopTab(ROUTE_BUILDS)
                                            vm.showBanner("Website packaged into APK / AAB / SRC!")
                                        }
                                    },
                                    onOpenProject = { proj ->
                                        vm.selectProject(proj.id)
                                        navController.navigate("workspace/${proj.id}")
                                    },
                                    onDeleteProject = { proj -> vm.deleteProject(proj) }
                                )
                            }

                            composable(ROUTE_URL_TO_APP) {
                                UrlToAppScreen(
                                    urlCheckState = urlCheckState,
                                    onCheckUrl = { url -> vm.checkWebsiteUrl(url) },
                                    onPreviewUrlApp = { url, name, nativeBar, tabs ->
                                        vm.prepareUrlPreviewProject(url, name, nativeBar, tabs)
                                        previewDirectUrl = url
                                        navController.navigate(ROUTE_PREVIEW)
                                    },
                                    onBuildUrlApp = { url, offline, name, nativeBar, tabs ->
                                        vm.buildWebsiteUrl(
                                            rawUrl = url,
                                            offlineSnapshot = offline,
                                            customAppName = name,
                                            nativeBottomBar = nativeBar,
                                            bottomBarTabs = tabs
                                        ) {
                                            vm.resetBuildState()
                                            navigateTopTab(ROUTE_BUILDS)
                                            vm.showBanner("Built $name (APK + AAB + SRC)!")
                                        }
                                    }
                                )
                            }

                            composable(ROUTE_BUILDS) {
                                BuildsScreen(
                                    builds = builds,
                                    onEditProject = { projectId ->
                                        vm.selectProject(projectId)
                                        navController.navigate("workspace/$projectId")
                                    },
                                    onDeleteBuild = { record -> vm.deleteBuild(record) },
                                    onShareFile = { path, mime ->
                                        val intent = vm.createShareIntent(path, mime)
                                        if (intent != null) {
                                            context.startActivity(Intent.createChooser(intent, "Share package"))
                                        } else {
                                            vm.showBanner("Build file not found")
                                        }
                                    },
                                    onInspectFile = { path ->
                                        vm.inspectBuildFile(path)
                                        navigateTopTab(ROUTE_INSPECTOR)
                                    },
                                    onExportFile = { src, destUri -> vm.exportBuildFileToUri(src, destUri) }
                                )
                            }

                            composable(ROUTE_INSPECTOR) {
                                InspectorScreen(
                                    signingKeyInfo = signingKeyInfo,
                                    inspectionState = inspectionState,
                                    onRotateKey = { vm.rotateSigningKey() },
                                    onOpenUri = { uri -> vm.inspectUri(uri) }
                                )
                            }

                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(
                                    settings = settings,
                                    signingKeyInfo = signingKeyInfo,
                                    onBack = { navController.popBackStack() },
                                    onToggleDarkMode = { vm.setDarkMode(it) },
                                    onClearCache = { vm.clearCache() },
                                    onSelectExportFormat = { vm.setDefaultExportFormat(it) },
                                    onRotateKey = { vm.rotateSigningKey() },
                                    onOpenInspector = {
                                        navController.popBackStack()
                                        navigateTopTab(ROUTE_INSPECTOR)
                                    }
                                )
                            }

                            composable(ROUTE_WORKSPACE) { entry ->
                                val projectId = entry.arguments?.getString("projectId") ?: return@composable
                                LaunchedEffect(projectId) { vm.selectProject(projectId) }
                                val project = activeProject
                                if (project != null) {
                                    WorkspaceScreen(
                                        project = project,
                                        files = activeFiles,
                                        onClose = { navController.popBackStack() },
                                        onOpenPublish = { navController.navigate("publish/$projectId") },
                                        onOpenPreview = {
                                            previewDirectUrl = null
                                            navController.navigate(ROUTE_PREVIEW)
                                        },
                                        onEditFile = { file ->
                                            val encoded = URLEncoder.encode(file.relativePath, "UTF-8")
                                            navController.navigate("editor/$projectId/$encoded")
                                        },
                                        onCreateNewFile = { name, content ->
                                            vm.createOrUpdateFile(projectId, name, content)
                                            val encoded = URLEncoder.encode(name, "UTF-8")
                                            navController.navigate("editor/$projectId/$encoded")
                                        },
                                        onDeleteFile = { file -> vm.deleteFile(projectId, file.relativePath) },
                                        onSetEntrypoint = { file -> vm.setEntrypoint(projectId, file.relativePath) },
                                        onImportFiles = { uris -> vm.importFiles(projectId, uris) }
                                    )
                                }
                            }

                            composable(ROUTE_EDITOR) { entry ->
                                val projectId = entry.arguments?.getString("projectId") ?: return@composable
                                val encodedPath = entry.arguments?.getString("filePath") ?: return@composable
                                val relPath = remember(encodedPath) { URLDecoder.decode(encodedPath, "UTF-8") }
                                var initialText by remember(projectId, relPath) { mutableStateOf<String?>(null) }

                                LaunchedEffect(projectId, relPath) {
                                    initialText = vm.fileStorage.readTextFile(projectId, relPath)
                                }

                                val loaded = initialText
                                if (loaded != null) {
                                    CodeEditorScreen(
                                        filePath = relPath,
                                        initialContent = loaded,
                                        onSave = { newCode -> vm.createOrUpdateFile(projectId, relPath, newCode) },
                                        onSaveAndPreview = { newCode ->
                                            vm.createOrUpdateFile(projectId, relPath, newCode)
                                            previewDirectUrl = null
                                            navController.navigate(ROUTE_PREVIEW)
                                        },
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                            }

                            composable(ROUTE_PUBLISH) { entry ->
                                val projectId = entry.arguments?.getString("projectId") ?: return@composable
                                LaunchedEffect(projectId) { vm.selectProject(projectId) }
                                val project = activeProject
                                if (project != null) {
                                    PublishScreen(
                                        project = project,
                                        projectFiles = activeFiles,
                                        buildState = buildState,
                                        onBack = { navController.popBackStack() },
                                        onPreview = { updated ->
                                            vm.updateProjectConfig(updated)
                                            previewDirectUrl = null
                                            navController.navigate(ROUTE_PREVIEW)
                                        },
                                        onPickCustomIcon = { uri -> vm.setCustomIcon(projectId, uri) },
                                        onUpdateProject = { updated -> vm.updateProjectConfig(updated) },
                                        onBuild = { finalConfig ->
                                            vm.buildProject(finalConfig) {
                                                vm.resetBuildState()
                                                navController.popBackStack(ROUTE_HOME, inclusive = false)
                                                navigateTopTab(ROUTE_BUILDS)
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Built ${finalConfig.name} successfully!")
                                                }
                                            }
                                        },
                                        onDismissBuildState = { vm.resetBuildState() }
                                    )
                                }
                            }

                            composable(ROUTE_PREVIEW) {
                                val proj = activeProject
                                WebPreviewScreen(
                                    project = proj,
                                    projectDir = proj?.let { vm.fileStorage.projectDir(it.id) },
                                    directUrl = previewDirectUrl,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showCreateDialog) {
            CreateProjectDialog(
                onDismiss = { showCreateDialog = false },
                onCreate = { name, template, colorHex, uris ->
                    showCreateDialog = false
                    vm.createProject(name, template, colorHex, uris) { newId ->
                        navController.navigate("workspace/$newId")
                    }
                }
            )
        }

        // Global Build Progress Dialog for Website URL build from Home or URL to App tab
        if ((currentRoute == ROUTE_HOME || currentRoute == ROUTE_URL_TO_APP) &&
            (buildState is BuildUiState.Building || buildState is BuildUiState.Error)
        ) {
            AlertDialog(
                onDismissRequest = { if (buildState is BuildUiState.Error) vm.resetBuildState() },
                title = {
                    Text(if (buildState is BuildUiState.Building) "Building URL Package..." else "Build Error")
                },
                text = {
                    when (val st = buildState) {
                        is BuildUiState.Building -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(st.status)
                            }
                        }
                        is BuildUiState.Error -> Text(st.message)
                        else -> Unit
                    }
                },
                confirmButton = {
                    if (buildState is BuildUiState.Error) {
                        TextButton(onClick = { vm.resetBuildState() }) { Text("Close") }
                    }
                }
            )
        }
    }
}
