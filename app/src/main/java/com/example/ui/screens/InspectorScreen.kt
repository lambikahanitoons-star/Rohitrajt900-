package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.PackageInspectionReport
import com.example.engine.SigningKeyInfo
import com.example.ui.InspectionUiState
import com.example.ui.components.AdBannerSlot
import com.example.ui.components.ApkifyAdPlacement
import com.example.ui.components.SectionCard
import com.example.ui.components.bouncyPress
import com.example.ui.formatBytes
import com.example.ui.theme.BrandEmerald
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun InspectorScreen(
    signingKeyInfo: SigningKeyInfo?,
    inspectionState: InspectionUiState,
    onRotateKey: () -> Unit,
    onOpenUri: (Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val openPackageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onOpenUri(uri)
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
                    text = "Inspector",
                    style = MaterialTheme.typography.headlineLarge
                )
            }

            // Signing Key (RSA-2048) Card
            item {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Signing Key (${signingKeyInfo?.algorithm ?: "RSA-2048"})",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "SHA-256:\n${signingKeyInfo?.sha256Formatted ?: "Generating RSA-2048 keypair..."}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .padding(14.dp)
                                .testTag("signing_key_fingerprint")
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(
                            onClick = onRotateKey,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.testTag("rotate_key_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Rotate Key")
                        }
                    }
                }
            }

            // Open .APK or .AAB Button
            item {
                val openInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = { openPackageLauncher.launch(arrayOf("*/*")) },
                    interactionSource = openInteraction,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .bouncyPress(openInteraction)
                        .testTag("open_apk_aab_button")
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text("Open .APK or .AAB", style = MaterialTheme.typography.titleMedium)
                }
            }

            // Inspection Result Area
            item {
                when (inspectionState) {
                    InspectionUiState.Empty -> {
                        SectionCard {
                            Text(
                                text = "Select an APK or AAB to inspect",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    InspectionUiState.Loading -> {
                        SectionCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(12.dp))
                                Text("Inspecting binary package & signatures...")
                            }
                        }
                    }
                    is InspectionUiState.Error -> {
                        SectionCard {
                            Text(
                                text = inspectionState.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                    is InspectionUiState.Loaded -> {
                        InspectionReportView(inspectionState.report)
                    }
                }
            }

            item {
                AdBannerSlot(placement = ApkifyAdPlacement.NATIVE_ASYNC)
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun InspectionReportView(report: PackageInspectionReport) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    tint = BrandEmerald
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = report.fileName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(10.dp))
            InspectRow("Format", report.formatType)
            InspectRow("Size", "${formatBytes(report.fileSizeBytes)} (${report.totalEntries} ZIP entries)")
            InspectRow("Package", report.packageName)
            InspectRow("App Label", report.appLabel)
            InspectRow("Version", "${report.versionName} (code ${report.versionCode ?: "-"})")
            InspectRow("SDK", "minSdk ${report.minSdk ?: "-"} • targetSdk ${report.targetSdk ?: "-"}")
            InspectRow("DEX / Resources", "DEX=${if (report.hasDex) "Yes" else "No"} • Res=${if (report.hasResources) "Yes" else "No"}")
            InspectRow("APK Sig v2 Block", if (report.hasApkV2Block) "Present (Verified)" else "v1 JAR Signed")
        }

        if (report.certSha256 != null) {
            SectionCard {
                Text(
                    text = "Package Certificate",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                if (report.certSubject != null) {
                    Text(report.certSubject, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    text = "SHA-256:\n${report.certSha256}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        SectionCard {
            Text(
                text = "Permissions (${report.permissions.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            report.permissions.forEach { perm ->
                Text(
                    text = "• $perm",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        if (report.webAssets.isNotEmpty()) {
            SectionCard {
                Text(
                    text = "Bundled HTML / PHP / Web Assets (${report.webAssets.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                report.webAssets.forEach { asset ->
                    Text(
                        text = "• assets/www/$asset",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun InspectRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}
