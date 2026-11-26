package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DEFAULT_NAV_TABS
import com.example.data.model.NativeNavTabConfig
import com.example.ui.UrlCheckUiState
import com.example.ui.components.AdBannerSlot
import com.example.ui.components.ApkifyAdPlacement
import com.example.ui.components.SectionCard
import com.example.ui.components.bouncyPress
import com.example.ui.theme.BrandEmerald

@Composable
fun UrlToAppScreen(
    urlCheckState: UrlCheckUiState,
    onCheckUrl: (String) -> Unit,
    onPreviewUrlApp: (url: String, appName: String, nativeBottomBar: Boolean, tabs: List<NativeNavTabConfig>) -> Unit,
    onBuildUrlApp: (url: String, offlineSnapshot: Boolean, appName: String, nativeBottomBar: Boolean, tabs: List<NativeNavTabConfig>) -> Unit,
    modifier: Modifier = Modifier
) {
    var urlInput by rememberSaveable { mutableStateOf("https://example.com") }
    var appName by rememberSaveable { mutableStateOf("MyWebApp") }
    var offlineSnapshot by rememberSaveable { mutableStateOf(false) }
    var enableNativeBottomBar by rememberSaveable { mutableStateOf(true) }
    var previewSelectedTab by remember { mutableIntStateOf(0) }

    val navTabs = remember {
        mutableStateListOf<NativeNavTabConfig>().apply { addAll(DEFAULT_NAV_TABS) }
    }

    fun normalizeHttps(raw: String): String {
        val t = raw.trim()
        return when {
            t.isEmpty() -> "https://example.com"
            t.startsWith("https://", true) || t.startsWith("http://", true) -> t
            else -> "https://$t"
        }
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
                Column {
                    Text(
                        text = "URL to App",
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Text(
                        text = "Convert any https:// website into an Android APK, AAB, and Gradle SRC project with a Native Bottom Bar",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // URL & App Name Card
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Https,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Website Endpoint", style = MaterialTheme.typography.titleLarge)
                        }
                        TextButton(onClick = {
                            val n = normalizeHttps(urlInput)
                            urlInput = n
                            onCheckUrl(n)
                        }) {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Check")
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        label = { Text("https:// URL") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = BrandEmerald
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("url_to_app_input")
                    )

                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = appName,
                        onValueChange = { appName = it },
                        singleLine = true,
                        label = { Text("App Name") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    AnimatedVisibility(
                        visible = urlCheckState !is UrlCheckUiState.Idle,
                        enter = fadeIn() + expandVertically(spring()),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        when (urlCheckState) {
                            UrlCheckUiState.Checking -> {
                                Row(
                                    modifier = Modifier.padding(top = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Verifying https:// endpoint...", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            is UrlCheckUiState.Result -> {
                                val res = urlCheckState.info
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (res.reachable) BrandEmerald.copy(alpha = 0.12f)
                                    else MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (res.reachable) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                            contentDescription = null,
                                            tint = if (res.reachable) BrandEmerald else MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (res.reachable) "HTTP ${res.statusCode} • ${res.latencyMs}ms • ${res.title}"
                                            else res.errorMessage ?: "Unreachable",
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Offline Snapshot", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Download HTML snapshot inside APK, AAB & SRC",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = offlineSnapshot,
                            onCheckedChange = { offlineSnapshot = it }
                        )
                    }
                }
            }

            // Native Bottom Bar Customizer & Live Preview Card
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Native Bottom Bar", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Include a native Material 3 bottom navigation bar in your generated APK & SRC app",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = enableNativeBottomBar,
                            onCheckedChange = { enableNativeBottomBar = it },
                            modifier = Modifier.testTag("url_native_bottom_bar_switch")
                        )
                    }

                    AnimatedVisibility(
                        visible = enableNativeBottomBar,
                        enter = fadeIn() + expandVertically(spring()),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(modifier = Modifier.padding(top = 14.dp)) {
                            Text(
                                text = "Live Bottom Bar Preview",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                NavigationBar {
                                    navTabs.forEachIndexed { idx, tab ->
                                        NavigationBarItem(
                                            selected = previewSelectedTab == idx,
                                            onClick = { previewSelectedTab = idx },
                                            icon = { Icon(iconForTabKey(tab.iconKey), contentDescription = tab.label) },
                                            label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Navigation Tabs (${navTabs.size}/5)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                if (navTabs.size < 5) {
                                    TextButton(
                                        onClick = {
                                            navTabs.add(
                                                NativeNavTabConfig(
                                                    label = "Page ${navTabs.size + 1}",
                                                    iconKey = "explore",
                                                    target = normalizeHttps(urlInput)
                                                )
                                            )
                                        }
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Add Tab")
                                    }
                                }
                            }

                            navTabs.forEachIndexed { index, tab ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            IconButton(
                                                onClick = {
                                                    val keys = listOf("home", "explore", "shop", "info", "refresh", "share")
                                                    val nextKey = keys[(keys.indexOf(tab.iconKey) + 1) % keys.size]
                                                    navTabs[index] = tab.copy(iconKey = nextKey)
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = iconForTabKey(tab.iconKey),
                                                    contentDescription = "Cycle icon",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            OutlinedTextField(
                                                value = tab.label,
                                                onValueChange = { navTabs[index] = tab.copy(label = it) },
                                                singleLine = true,
                                                label = { Text("Tab Label") },
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (navTabs.size > 2) {
                                                IconButton(onClick = {
                                                    navTabs.removeAt(index)
                                                    previewSelectedTab = previewSelectedTab.coerceAtMost(navTabs.lastIndex)
                                                }) {
                                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove tab")
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = tab.target,
                                            onValueChange = { navTabs[index] = tab.copy(target = it) },
                                            singleLine = true,
                                            label = { Text("Target URL or action:refresh / action:share") },
                                            placeholder = { Text(normalizeHttps(urlInput)) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Action Buttons: Preview + Build APK / AAB / SRC
            item {
                val previewInteraction = remember { MutableInteractionSource() }
                val buildInteraction = remember { MutableInteractionSource() }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val n = normalizeHttps(urlInput)
                            urlInput = n
                            onPreviewUrlApp(n, appName, enableNativeBottomBar, navTabs.toList())
                        },
                        interactionSource = previewInteraction,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .bouncyPress(previewInteraction)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Live Preview with Native Bottom Bar", style = MaterialTheme.typography.titleSmall)
                    }

                    Button(
                        onClick = {
                            val n = normalizeHttps(urlInput)
                            urlInput = n
                            onBuildUrlApp(n, offlineSnapshot, appName, enableNativeBottomBar, navTabs.toList())
                        },
                        interactionSource = buildInteraction,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .bouncyPress(buildInteraction)
                            .testTag("url_to_app_build_button")
                    ) {
                        Icon(Icons.Filled.Build, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Build APK, AAB & SRC App",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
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

fun iconForTabKey(key: String) = when (key) {
    "explore" -> Icons.Filled.Explore
    "shop" -> Icons.Filled.ShoppingBag
    "info" -> Icons.Filled.Info
    "refresh" -> Icons.Filled.Refresh
    "share" -> Icons.Filled.Share
    else -> Icons.Filled.Home
}
