package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BuildRecordEntity
import com.example.ui.components.AdBannerSlot
import com.example.ui.components.ApkifyAdPlacement
import com.example.ui.components.BrandAppIcon
import com.example.ui.components.SectionCard
import com.example.ui.components.bouncyPress
import com.example.ui.formatBytes
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BuildsScreen(
    builds: List<BuildRecordEntity>,
    onEditProject: (String) -> Unit,
    onDeleteBuild: (BuildRecordEntity) -> Unit,
    onShareFile: (path: String, mimeType: String) -> Unit,
    onInspectFile: (path: String) -> Unit,
    onExportFile: (sourcePath: String, destUri: android.net.Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingSavePath by remember { mutableStateOf<String?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val src = pendingSavePath
        if (uri != null && src != null) {
            onExportFile(src, uri)
        }
        pendingSavePath = null
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "Builds",
                    style = MaterialTheme.typography.headlineLarge
                )
            }

            if (builds.isEmpty()) {
                item {
                    SectionCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Inventory2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "No built packages yet",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Publish any HTML, PHP, or Website project from Home to generate signed .APK and .AAB files.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(builds, key = { it.id }) { build ->
                    BuildRecordCard(
                        record = build,
                        onEdit = { onEditProject(build.projectId) },
                        onDelete = { onDeleteBuild(build) },
                        onSaveApk = {
                            build.apkPath?.let { path ->
                                pendingSavePath = path
                                saveLauncher.launch(File(path).name)
                            }
                        },
                        onShareApk = {
                            build.apkPath?.let { onShareFile(it, "application/vnd.android.package-archive") }
                        },
                        onInspectApk = {
                            build.apkPath?.let(onInspectFile)
                        },
                        onSaveAab = {
                            build.aabPath?.let { path ->
                                pendingSavePath = path
                                saveLauncher.launch(File(path).name)
                            }
                        },
                        onShareAab = {
                            build.aabPath?.let { onShareFile(it, "application/octet-stream") }
                        },
                        onInspectAab = {
                            build.aabPath?.let(onInspectFile)
                        },
                        onSaveSrc = {
                            build.srcZipPath?.let { path ->
                                pendingSavePath = path
                                saveLauncher.launch(File(path).name)
                            }
                        },
                        onShareSrc = {
                            build.srcZipPath?.let { onShareFile(it, "application/zip") }
                        }
                    )
                }
            }

            item {
                AdBannerSlot(placement = ApkifyAdPlacement.BANNER_300X250)
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun BuildRecordCard(
    record: BuildRecordEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSaveApk: () -> Unit,
    onShareApk: () -> Unit,
    onInspectApk: () -> Unit,
    onSaveAab: () -> Unit,
    onShareAab: () -> Unit,
    onInspectAab: () -> Unit,
    onSaveSrc: () -> Unit,
    onShareSrc: () -> Unit
) {
    val timeStr = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(record.createdAt))

    SectionCard(modifier = Modifier.testTag("build_card_${record.appName}")) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandAppIcon(
                colorHex = record.iconColorHex,
                customIconPath = record.customIconPath,
                size = 50.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = record.appName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "v${record.versionName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = record.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$timeStr • ${record.formatLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Edit project",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete build",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (record.apkPath != null) {
            Spacer(Modifier.height(14.dp))
            PackageActionRow(
                label = ".APK (${formatBytes(record.apkSizeBytes)})",
                icon = Icons.Filled.Download,
                onPrimaryClick = onSaveApk,
                onShareClick = onShareApk,
                onInspectClick = onInspectApk
            )
        }

        if (record.aabPath != null) {
            Spacer(Modifier.height(10.dp))
            PackageActionRow(
                label = ".AAB (${formatBytes(record.aabSizeBytes)})",
                icon = Icons.Filled.Archive,
                onPrimaryClick = onSaveAab,
                onShareClick = onShareAab,
                onInspectClick = onInspectAab
            )
        }

        if (record.srcZipPath != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val srcInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onSaveSrc,
                    interactionSource = srcInteraction,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .bouncyPress(srcInteraction)
                ) {
                    Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = ".SRC Project (${formatBytes(record.srcZipSizeBytes)})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedIconButton(
                    onClick = onShareSrc,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share Android SRC ZIP",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun PackageActionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onPrimaryClick: () -> Unit,
    onShareClick: () -> Unit,
    onInspectClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val primaryInteraction = remember { MutableInteractionSource() }
        Button(
            onClick = onPrimaryClick,
            interactionSource = primaryInteraction,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .bouncyPress(primaryInteraction)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }

        OutlinedIconButton(
            onClick = onShareClick,
            shape = CircleShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = "Share $label",
                tint = MaterialTheme.colorScheme.primary
            )
        }

        OutlinedIconButton(
            onClick = onInspectClick,
            shape = CircleShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Inspect $label",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
