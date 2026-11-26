package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ProjectEntity
import com.example.data.model.ProjectFileItem
import com.example.data.model.ProjectFileType
import com.example.ui.formatBytes
import com.example.ui.theme.BrandAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WorkspaceScreen(
    project: ProjectEntity,
    files: List<ProjectFileItem>,
    onClose: () -> Unit,
    onOpenPublish: () -> Unit,
    onOpenPreview: () -> Unit,
    onEditFile: (ProjectFileItem) -> Unit,
    onCreateNewFile: (fileName: String, initialContent: String) -> Unit,
    onDeleteFile: (ProjectFileItem) -> Unit,
    onSetEntrypoint: (ProjectFileItem) -> Unit,
    onImportFiles: (List<Uri>) -> Unit
) {
    var selectedFilter by remember { mutableStateOf("ALL") }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFileExtension by remember { mutableStateOf("php") }

    val docImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportFiles(uris)
    }

    val mediaImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) onImportFiles(uris)
    }

    val pdfImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportFiles(uris)
    }

    val filteredFiles = remember(files, selectedFilter) {
        when (selectedFilter) {
            "HTML/JS" -> files.filter {
                it.type == ProjectFileType.HTML || it.type == ProjectFileType.JS || it.type == ProjectFileType.CSS
            }
            "PHP" -> files.filter { it.type == ProjectFileType.PHP }
            "Image" -> files.filter { it.type == ProjectFileType.IMAGE }
            "Media" -> files.filter { it.type == ProjectFileType.MEDIA }
            "PDF" -> files.filter { it.type == ProjectFileType.PDF }
            else -> files
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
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
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Top Bar
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = project.name,
                                style = MaterialTheme.typography.headlineMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${project.packageName} • Entry: ${project.homepage}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("workspace_close_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close project")
                        }
                    }
                }

                // Publish Your App Orange CTA
                item {
                    Button(
                        onClick = onOpenPublish,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandAmber,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .testTag("publish_your_app_button")
                    ) {
                        Icon(Icons.Filled.Publish, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Publish Your App",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Website Header + Action Icons
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Website",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onOpenPreview,
                                modifier = Modifier.testTag("workspace_preview_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Run Live Preview",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = {
                                    newFileExtension = "php"
                                    showNewFileDialog = true
                                },
                                modifier = Modifier.testTag("workspace_add_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Create new HTML/PHP/JS/CSS file"
                                )
                            }
                            IconButton(
                                onClick = { docImporter.launch(arrayOf("*/*")) },
                                modifier = Modifier.testTag("workspace_import_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NoteAdd,
                                    contentDescription = "Import files or ZIP"
                                )
                            }
                        }
                    }
                }

                // Quick Category Chips (HTML/JS, PHP, Image, Media, PDF)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedFilter == "ALL",
                            onClick = { selectedFilter = "ALL" },
                            label = { Text("All (${files.size})") }
                        )
                        FilterChip(
                            selected = selectedFilter == "HTML/JS",
                            onClick = {
                                selectedFilter = if (selectedFilter == "HTML/JS") "ALL" else "HTML/JS"
                            },
                            leadingIcon = { Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("HTML/JS") }
                        )
                        FilterChip(
                            selected = selectedFilter == "PHP",
                            onClick = {
                                if (selectedFilter == "PHP") {
                                    selectedFilter = "ALL"
                                } else {
                                    selectedFilter = "PHP"
                                    if (files.none { it.type == ProjectFileType.PHP }) {
                                        newFileExtension = "php"
                                        showNewFileDialog = true
                                    }
                                }
                            },
                            leadingIcon = { Icon(Icons.Filled.Terminal, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("PHP") }
                        )
                        FilterChip(
                            selected = selectedFilter == "Image",
                            onClick = {
                                mediaImporter.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Image") }
                        )
                        FilterChip(
                            selected = selectedFilter == "Media",
                            onClick = {
                                mediaImporter.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            leadingIcon = { Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Media") }
                        )
                        FilterChip(
                            selected = selectedFilter == "PDF",
                            onClick = {
                                pdfImporter.launch(arrayOf("application/pdf"))
                            },
                            leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("PDF") }
                        )
                    }
                }

                // File List Container Card
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (filteredFiles.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "No matching files yet",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    TextButton(onClick = {
                                        newFileExtension = if (selectedFilter == "PHP") "php" else "html"
                                        showNewFileDialog = true
                                    }) {
                                        Text("+ Create ${if (selectedFilter == "PHP") "PHP" else "HTML"} file")
                                    }
                                }
                            } else {
                                filteredFiles.forEach { file ->
                                    WorkspaceFileRow(
                                        file = file,
                                        onClick = { if (file.isTextEditable) onEditFile(file) else onOpenPreview() },
                                        onSetEntrypoint = { onSetEntrypoint(file) },
                                        onDelete = { onDeleteFile(file) }
                                    )
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (showNewFileDialog) {
        NewProjectFileDialog(
            initialExt = newFileExtension,
            onDismiss = { showNewFileDialog = false },
            onCreate = { fileName, template ->
                onCreateNewFile(fileName, template)
                showNewFileDialog = false
            }
        )
    }
}

@Composable
private fun WorkspaceFileRow(
    file: ProjectFileItem,
    onClick: () -> Unit,
    onSetEntrypoint: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(file.lastModified))
    val icon = when (file.type) {
        ProjectFileType.HTML -> Icons.Filled.Description
        ProjectFileType.PHP -> Icons.Filled.Terminal
        ProjectFileType.JS, ProjectFileType.CSS -> Icons.Filled.Code
        ProjectFileType.IMAGE -> Icons.Filled.Image
        ProjectFileType.MEDIA -> Icons.Filled.Movie
        ProjectFileType.PDF -> Icons.Filled.PictureAsPdf
        ProjectFileType.OTHER -> Icons.Filled.Description
    }
    val tint = when {
        file.isEntrypoint -> MaterialTheme.colorScheme.onSurface
        file.type == ProjectFileType.PHP -> Color(0xFF7C3AED)
        else -> MaterialTheme.colorScheme.primary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag("workspace_file_${file.relativePath}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(26.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.relativePath,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$dateStr • ${formatBytes(file.sizeBytes)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (file.isEntrypoint) {
            IconButton(onClick = onSetEntrypoint) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = "Homepage Entrypoint",
                    tint = BrandAmber
                )
            }
        } else {
            if (file.type == ProjectFileType.HTML || file.type == ProjectFileType.PHP) {
                IconButton(onClick = onSetEntrypoint) {
                    Icon(
                        imageVector = Icons.Filled.StarOutline,
                        contentDescription = "Set as Homepage",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (file.isTextEditable) {
                IconButton(onClick = onClick) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit ${file.name}",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete ${file.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun NewProjectFileDialog(
    initialExt: String,
    onDismiss: () -> Unit,
    onCreate: (fileName: String, content: String) -> Unit
) {
    var name by remember { mutableStateOf(if (initialExt == "php") "page.php" else "page.html") }
    var selectedType by remember { mutableStateOf(initialExt) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("php", "html", "js", "css").forEach { ext ->
                        FilterChip(
                            selected = selectedType == ext,
                            onClick = {
                                selectedType = ext
                                val base = name.substringBeforeLast('.', "script")
                                name = "$base.$ext"
                            },
                            label = { Text(".${ext.uppercase()}") }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("File name") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val safeName = name.trim().ifEmpty { "untitled.$selectedType" }
                val starter = when (safeName.substringAfterLast('.', "").lowercase()) {
                    "php" -> "<?php\n\$title = \"PHP Page\";\necho \"<h1>\" . htmlspecialchars(\$title) . \"</h1>\";\necho \"<p>Generated at \" . date(\"H:i:s\") . \"</p>\";\n?>\n"
                    "html", "htm" -> "<!DOCTYPE html>\n<html>\n<head>\n  <meta charset=\"UTF-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n  <title>New Page</title>\n</head>\n<body>\n  <h1>Hello World</h1>\n</body>\n</html>\n"
                    "js" -> "console.log('Script loaded');\n"
                    "css" -> "body { font-family: system-ui, sans-serif; }\n"
                    else -> ""
                }
                onCreate(safeName, starter)
            }) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
