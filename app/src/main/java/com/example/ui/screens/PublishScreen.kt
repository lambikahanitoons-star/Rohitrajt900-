package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ExportFormat
import com.example.data.model.ProjectEntity
import com.example.data.model.ProjectFileItem
import com.example.data.model.ScreenRotation
import com.example.data.model.generatePackageName
import com.example.ui.BuildUiState
import com.example.ui.components.BrandAppIcon
import com.example.ui.components.ColorSwatchRow
import com.example.ui.components.OptionSwitchRow
import com.example.ui.components.SectionCard
import com.example.ui.components.TitleBarColorDialog
import com.example.ui.theme.IconSwatchColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublishScreen(
    project: ProjectEntity,
    projectFiles: List<ProjectFileItem>,
    buildState: BuildUiState,
    onBack: () -> Unit,
    onPreview: (ProjectEntity) -> Unit,
    onPickCustomIcon: (Uri) -> Unit,
    onUpdateProject: (ProjectEntity) -> Unit,
    onBuild: (ProjectEntity) -> Unit,
    onDismissBuildState: () -> Unit
) {
    var draft by remember(project) { mutableStateOf(project) }
    var versionCodeText by remember(project.versionCode) { mutableStateOf(project.versionCode.toString()) }
    var showColorDialog by remember { mutableStateOf(false) }
    var rotationMenuExpanded by remember { mutableStateOf(false) }
    var homepageMenuExpanded by remember { mutableStateOf(false) }

    val customIconPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickCustomIcon(uri)
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        onUpdateProject(draft)
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Publish", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = draft.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        onUpdateProject(draft)
                        onPreview(draft)
                    }) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Preview",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 3.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = { onBuild(draft) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .height(54.dp)
                            .testTag("publish_build_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Build", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // App Icon Card
                item {
                    SectionCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "App Icon",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(
                                onClick = {
                                    customIconPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Custom Image")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            BrandAppIcon(
                                colorHex = draft.iconColorHex,
                                customIconPath = draft.customIconPath,
                                size = 76.dp
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        ColorSwatchRow(
                            colors = IconSwatchColors,
                            selectedHex = draft.iconColorHex,
                            onSelect = { hex ->
                                draft = draft.copy(iconColorHex = hex, customIconPath = null)
                                onUpdateProject(draft)
                            }
                        )
                    }
                }

                // Export Format Card
                item {
                    SectionCard {
                        Text(
                            text = "Export Format",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(12.dp))
                        ExportFormatRow(
                            selected = draft.exportFormatEnum(),
                            onSelect = { fmt ->
                                draft = draft.copy(exportFormat = fmt.name)
                                onUpdateProject(draft)
                            }
                        )
                    }
                }

                // Application Metadata Card
                item {
                    SectionCard {
                        Text(
                            text = "Application Name",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = draft.name,
                            onValueChange = { draft = draft.copy(name = it) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .testTag("publish_app_name_input")
                        )

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Package Name",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = draft.packageName,
                            onValueChange = { draft = draft.copy(packageName = it) },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        draft = draft.copy(packageName = generatePackageName(draft.name))
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoFixHigh,
                                        contentDescription = "Auto-generate package name",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .testTag("publish_package_name_input")
                        )

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Version Name",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = draft.versionName,
                            onValueChange = { draft = draft.copy(versionName = it) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        )

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Version Code",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = versionCodeText,
                            onValueChange = { txt ->
                                versionCodeText = txt.filter { it.isDigit() }
                                val parsed = versionCodeText.toIntOrNull() ?: 1
                                draft = draft.copy(versionCode = parsed.coerceAtLeast(1))
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        )
                    }
                }

                // Title Bar Color, Screen Rotation, Homepage Card
                item {
                    SectionCard {
                        Text(
                            text = "Title Bar Color",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val barPreviewColor = runCatching {
                            Color(android.graphics.Color.parseColor(draft.titleBarColorHex))
                        }.getOrDefault(Color(0xFF3F51B5))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showColorDialog = true }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(barPreviewColor)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = draft.titleBarColorHex.uppercase(),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Palette,
                                contentDescription = "Pick color",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Screen Rotation",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Box {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { rotationMenuExpanded = true }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = draft.screenRotationEnum().label,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = rotationMenuExpanded,
                                onDismissRequest = { rotationMenuExpanded = false }
                            ) {
                                ScreenRotation.entries.forEach { rot ->
                                    DropdownMenuItem(
                                        text = { Text(rot.label) },
                                        onClick = {
                                            draft = draft.copy(screenRotation = rot.name)
                                            rotationMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Homepage",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val entryCandidates = projectFiles
                            .filter { it.relativePath.endsWith(".html", true) || it.relativePath.endsWith(".php", true) }
                            .map { it.relativePath }
                            .ifEmpty { listOf(draft.homepage) }
                        Box {
                            OutlinedTextField(
                                value = draft.homepage,
                                onValueChange = { draft = draft.copy(homepage = it) },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(onClick = { homepageMenuExpanded = true }) {
                                        Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose homepage file")
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                            )
                            DropdownMenu(
                                expanded = homepageMenuExpanded,
                                onDismissRequest = { homepageMenuExpanded = false }
                            ) {
                                entryCandidates.forEach { rel ->
                                    DropdownMenuItem(
                                        text = { Text(rel) },
                                        onClick = {
                                            draft = draft.copy(homepage = rel)
                                            homepageMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // More Options Card (all 10 options from screenshots + PHP Runtime Engine)
                item {
                    SectionCard {
                        Text(
                            text = "More Options",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        OptionSwitchRow(
                            title = "Fullscreen Mode",
                            checked = draft.fullscreenMode,
                            onCheckedChange = { draft = draft.copy(fullscreenMode = it) }
                        )
                        OptionSwitchRow(
                            title = "Hide Title Bar",
                            checked = draft.hideTitleBar,
                            onCheckedChange = { draft = draft.copy(hideTitleBar = it) }
                        )
                        OptionSwitchRow(
                            title = "Allow Long Press",
                            checked = draft.allowLongPress,
                            onCheckedChange = { draft = draft.copy(allowLongPress = it) }
                        )
                        OptionSwitchRow(
                            title = "Show Loading UI",
                            checked = draft.showLoadingUi,
                            onCheckedChange = { draft = draft.copy(showLoadingUi = it) }
                        )
                        OptionSwitchRow(
                            title = "Allow Zoom",
                            checked = draft.allowZoom,
                            onCheckedChange = { draft = draft.copy(allowZoom = it) }
                        )
                        OptionSwitchRow(
                            title = "PC Mode",
                            subtitle = "Use desktop browser User-Agent",
                            checked = draft.pcMode,
                            onCheckedChange = { draft = draft.copy(pcMode = it) }
                        )
                        OptionSwitchRow(
                            title = "Media Autoplay",
                            checked = draft.mediaAutoplay,
                            onCheckedChange = { draft = draft.copy(mediaAutoplay = it) }
                        )
                        OptionSwitchRow(
                            title = "Swipe to Refresh",
                            checked = draft.swipeToRefresh,
                            onCheckedChange = { draft = draft.copy(swipeToRefresh = it) }
                        )
                        OptionSwitchRow(
                            title = "External Links in Browser",
                            checked = draft.externalLinksInBrowser,
                            onCheckedChange = { draft = draft.copy(externalLinksInBrowser = it) }
                        )
                        OptionSwitchRow(
                            title = "Enable JavaScript",
                            checked = draft.enableJavaScript,
                            onCheckedChange = { draft = draft.copy(enableJavaScript = it) }
                        )
                        OptionSwitchRow(
                            title = "PHP Runtime Engine",
                            subtitle = "Execute <?php ... ?> scripts & forms on-device",
                            checked = draft.enablePhpRuntime,
                            onCheckedChange = { draft = draft.copy(enablePhpRuntime = it) }
                        )
                        OptionSwitchRow(
                            title = "Native Bottom Bar",
                            subtitle = "Include Material 3 bottom navigation in generated app & SRC",
                            checked = draft.nativeBottomBar,
                            onCheckedChange = { draft = draft.copy(nativeBottomBar = it) }
                        )
                    }
                }

                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    if (showColorDialog) {
        TitleBarColorDialog(
            currentHex = draft.titleBarColorHex,
            onSelect = { hex -> draft = draft.copy(titleBarColorHex = hex) },
            onDismiss = { showColorDialog = false }
        )
    }

    if (buildState is BuildUiState.Building || buildState is BuildUiState.Error) {
        AlertDialog(
            onDismissRequest = { if (buildState is BuildUiState.Error) onDismissBuildState() },
            title = {
                Text(if (buildState is BuildUiState.Building) "Building Package..." else "Build Failed")
            },
            text = {
                when (buildState) {
                    is BuildUiState.Building -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(buildState.status)
                        }
                    }
                    is BuildUiState.Error -> Text(buildState.message)
                    else -> Unit
                }
            },
            confirmButton = {
                if (buildState is BuildUiState.Error) {
                    TextButton(onClick = onDismissBuildState) { Text("Close") }
                }
            }
        )
    }
}

@Composable
fun ExportFormatRow(
    selected: ExportFormat,
    onSelect: (ExportFormat) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ExportFormat.entries.forEach { format ->
            val isSelected = format == selected
            OutlinedButton(
                onClick = { onSelect(format) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                ),
                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                    else Color.Transparent,
                    contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface
                ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = format.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
