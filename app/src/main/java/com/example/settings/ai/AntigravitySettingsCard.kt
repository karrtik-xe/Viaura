package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ai.AiFeaturesSettings
import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.AntigravityCliManager
import com.example.ai.AntigravityCliState
import com.example.ai.AntigravityHubClient
import com.example.ai.ensureModelsLoaded
import com.example.ai.loadModels
import com.example.ai.parseModelsJson
import com.example.ai.pickFastestModel
import com.example.ui.theme.AccentSkyBlue
import kotlinx.coroutines.launch

/**
 * Full-width Settings card for on-demand Antigravity CLI (`agy`) management,
 * Chrome OAuth sign-in, full-width scrollable Model Selector, and diagnostics log.
 * Feature: Settings > Advanced > AI Features > Antigravity.
 * Entry point: `settings/ai/AiFeaturesSettingsTab.kt`.
 * Documented in: `brain/categories/settings.md`.
 */
@Composable
internal fun AntigravitySettingsCard(
    settings: AiFeaturesSettings,
    isDark: Boolean,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    onUpdateSettings: ((AiFeaturesSettings) -> AiFeaturesSettings) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val cliState by AntigravityCliManager.state.collectAsState()
    val authState by AntigravityHubClient.authState.collectAsState()
    val diagLogs by AntigravityHubClient.diagnosticLogs.collectAsState()

    var showManualCallback by remember { mutableStateOf(false) }
    var callbackText by remember { mutableStateOf("") }
    var isForwardingCallback by remember { mutableStateOf(false) }
    var modelDropdownExpanded by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val refreshedCli = AntigravityCliManager.refreshState(context)
        AntigravityHubClient.hydrateFromPrefs(context)
        if (refreshedCli is AntigravityCliState.Installed && settings.antigravitySignedIn) {
            AntigravityHubClient.ensureModelsLoaded(context)
        }
    }

    LaunchedEffect(settings.antigravitySignedIn, cliState) {
        if (cliState is AntigravityCliState.Installed && settings.antigravitySignedIn) {
            AntigravityHubClient.ensureModelsLoaded(context)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                AntigravityHubClient.refreshOnResume(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val boxBg = if (isDark) Color(0x14FFFFFF) else Color(0x0A000000)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // -------- 1. On-Demand CLI Runtime Card --------
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(boxBg)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    ExpressiveIconBadge(
                        icon = Icons.Outlined.Terminal,
                        isDark = isDark,
                        size = 36.dp,
                        iconSize = 18.dp,
                        selected = cliState is AntigravityCliState.Installed,
                        tint = if (cliState is AntigravityCliState.Installed) Color.White else AccentSkyBlue
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Antigravity CLI (agy)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryText)
                        Text(
                            text = when (val s = cliState) {
                                AntigravityCliState.UnsupportedAbi -> "Requires arm64-v8a device"
                                AntigravityCliState.NotInstalled -> "Downloaded on-demand (not bundled in APK)"
                                AntigravityCliState.Checking -> "Checking latest release…"
                                is AntigravityCliState.Downloading -> "Downloading v${s.version}…"
                                AntigravityCliState.Verifying -> "Verifying SHA-512 checksum…"
                                AntigravityCliState.Installing -> "Extracting binary…"
                                is AntigravityCliState.Installed -> {
                                    val mb = String.format(java.util.Locale.US, "%.1f MB", s.sizeBytes / (1024f * 1024f))
                                    val upd = if (!s.latestVersion.isNullOrBlank() && s.latestVersion != s.version) " • Update v${s.latestVersion}" else ""
                                    "Installed v${s.version} ($mb)$upd"
                                }
                                is AntigravityCliState.Error -> s.message
                            },
                            fontSize = 11.5.sp,
                            color = when (cliState) {
                                is AntigravityCliState.Installed -> Color(0xFF10B981)
                                is AntigravityCliState.Error, AntigravityCliState.UnsupportedAbi -> Color(0xFFEF4444)
                                else -> secondaryText
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                when (val s = cliState) {
                    AntigravityCliState.UnsupportedAbi -> {
                        Text(
                            text = "Standalone agy runs natively on arm64-v8a Android devices only.",
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }
                    is AntigravityCliState.Downloading -> {
                        val frac = if (s.totalBytes > 0L) (s.downloadedBytes.toFloat() / s.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = AccentSkyBlue,
                            trackColor = if (isDark) Color(0x26FFFFFF) else Color(0x1A000000)
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            val dlMb = String.format(java.util.Locale.US, "%.1f", s.downloadedBytes / (1024f * 1024f))
                            val totMb = if (s.totalBytes > 0L) String.format(java.util.Locale.US, " / %.1f MB", s.totalBytes / (1024f * 1024f)) else " MB"
                            Text("$dlMb$totMb", fontSize = 11.sp, color = secondaryText)
                            Text(
                                text = "Cancel",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFEF4444),
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { AntigravityCliManager.cancel(context) }.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    AntigravityCliState.Checking, AntigravityCliState.Verifying, AntigravityCliState.Installing -> {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                            color = AccentSkyBlue,
                            trackColor = if (isDark) Color(0x26FFFFFF) else Color(0x1A000000)
                        )
                    }
                    is AntigravityCliState.Installed -> {
                        val hasUpdate = !s.latestVersion.isNullOrBlank() && s.latestVersion != s.version
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedActionButton(
                                label = if (hasUpdate) "Update v${s.latestVersion}" else "Check Update",
                                icon = Icons.Outlined.Update,
                                isDark = isDark,
                                borderColor = if (hasUpdate) AccentSkyBlue else borderColor,
                                primaryText = if (hasUpdate) AccentSkyBlue else primaryText,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (hasUpdate) AntigravityCliManager.installOrUpdate(context)
                                    else AntigravityCliManager.checkUpdate(context)
                                }
                            )
                            OutlinedActionButton(
                                label = "Remove",
                                icon = Icons.Outlined.DeleteOutline,
                                isDark = isDark,
                                borderColor = borderColor,
                                primaryText = Color(0xFFEF4444),
                                modifier = Modifier.weight(0.8f),
                                onClick = {
                                    scope.launch {
                                        AntigravityCliManager.uninstall(context)
                                        onUpdateSettings {
                                            AiFeaturesSettingsStore.load(context)
                                        }
                                        Toast.makeText(context, "Antigravity CLI removed", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                    }
                    AntigravityCliState.NotInstalled, is AntigravityCliState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(AccentSkyBlue)
                                .clickable { AntigravityCliManager.installOrUpdate(context) },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(Icons.Outlined.Download, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (cliState is AntigravityCliState.Error) "Retry Download & Install" else "Download & Install",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // -------- 2. Chrome OAuth Account Card --------
        if (cliState is AntigravityCliState.Installed) {
            val connected = authState.isSignedIn || settings.antigravitySignedIn
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(boxBg)
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        StyledIcon(
                            imageVector = if (connected) Icons.Outlined.CheckCircle else Icons.Outlined.OpenInBrowser,
                            contentDescription = null,
                            tint = if (connected) Color(0xFF10B981) else AccentSkyBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    connected -> authState.userName.ifBlank { settings.antigravityUserName.ifBlank { "Connected Account" } }
                                    authState.isSigningIn -> "Signing in with Chrome…"
                                    else -> "Google Account"
                                },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = when {
                                connected -> listOf(
                                    authState.userEmail.ifBlank { settings.antigravityUserEmail },
                                    authState.userTier.ifBlank { settings.antigravityUserTier }
                                ).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "Signed in and ready" }
                                authState.isSigningIn -> authState.statusMessage.ifBlank { "Complete sign-in in Chrome…" }
                                else -> "Sign in with Chrome to unlock free/account models"
                            }
                            Text(sub, fontSize = 11.5.sp, color = secondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (!authState.errorMessage.isNullOrBlank()) {
                        Text(
                            text = authState.errorMessage!!,
                            fontSize = 11.5.sp,
                            color = Color(0xFFEF4444),
                            lineHeight = 16.sp
                        )
                    }

                    if (connected) {
                        OutlinedActionButton(
                            label = "Sign Out",
                            icon = Icons.Outlined.Logout,
                            isDark = isDark,
                            borderColor = borderColor,
                            primaryText = Color(0xFFEF4444),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                scope.launch {
                                    AntigravityHubClient.signOut(context)
                                    onUpdateSettings { AiFeaturesSettingsStore.load(context) }
                                    Toast.makeText(context, "Signed out of Antigravity", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    } else if (authState.isSigningIn) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            color = AccentSkyBlue,
                            trackColor = if (isDark) Color(0x26FFFFFF) else Color(0x1A000000)
                        )
                        if (!authState.signInUrl.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AccentSkyBlue)
                                    .clickable {
                                        if (!AntigravityHubClient.openSignInUrlInBrowser(context)) {
                                            Toast.makeText(context, "Could not open browser. Use Copy Link.", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyledIcon(Icons.Outlined.OpenInBrowser, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open Browser", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!authState.signInUrl.isNullOrBlank()) {
                                OutlinedActionButton(
                                    label = "Copy Link",
                                    icon = Icons.Outlined.ContentCopy,
                                    isDark = isDark,
                                    borderColor = borderColor,
                                    primaryText = primaryText,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Antigravity Sign-In", authState.signInUrl))
                                        Toast.makeText(context, "Sign-in link copied", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                            OutlinedActionButton(
                                label = "Cancel",
                                icon = Icons.Outlined.Close,
                                isDark = isDark,
                                borderColor = borderColor,
                                primaryText = Color(0xFFEF4444),
                                modifier = Modifier.weight(1f),
                                onClick = { AntigravityHubClient.cancelSignIn(context) }
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showManualCallback = !showManualCallback }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StyledIcon(Icons.Outlined.Link, null, tint = AccentSkyBlue, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (showManualCallback) "Hide manual callback paste" else "Paste http://localhost callback URL",
                                fontSize = 11.5.sp,
                                color = AccentSkyBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        AnimatedVisibility(visible = showManualCallback) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ViauraOutlinedTextField(
                                    value = callbackText,
                                    onValueChange = { callbackText = it },
                                    label = "Redirect URL (http://localhost:…)",
                                    isDark = isDark,
                                    cornerRadius = 18.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (callbackText.isBlank()) AccentSkyBlue.copy(alpha = 0.4f) else AccentSkyBlue)
                                        .clickable(enabled = callbackText.isNotBlank() && !isForwardingCallback) {
                                            isForwardingCallback = true
                                            scope.launch {
                                                val res = AntigravityHubClient.forwardCallbackUrl(context, callbackText)
                                                isForwardingCallback = false
                                                res.fold(
                                                    onSuccess = { msg ->
                                                        callbackText = ""
                                                        showManualCallback = false
                                                        onUpdateSettings { AiFeaturesSettingsStore.load(context) }
                                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                    },
                                                    onFailure = { e ->
                                                        Toast.makeText(context, e.message ?: "Callback failed", Toast.LENGTH_LONG).show()
                                                    }
                                                )
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (isForwardingCallback) "Verifying…" else "Submit Callback", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(AccentSkyBlue)
                                .clickable {
                                    AntigravityHubClient.startSignIn(context)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(Icons.Outlined.OpenInBrowser, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Sign In with Chrome", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            }
                        }
                    }
                }
            }

            // Keep parent settings synced whenever sign-in succeeds asynchronously
            LaunchedEffect(authState.isSignedIn) {
                if (authState.isSignedIn != settings.antigravitySignedIn) {
                    onUpdateSettings { AiFeaturesSettingsStore.load(context) }
                }
            }

            // -------- 3. Full-Width Expandable Model Selector Card --------
            if (connected) {
                val cachedModels = remember(settings.antigravityModelsJson) {
                    AntigravityHubClient.parseModelsJson(settings.antigravityModelsJson)
                }
                val allModels = authState.models.ifEmpty { cachedModels }
                val autoPicked = remember(allModels) { AntigravityHubClient.pickFastestModel(allModels) }
                val activeLabel = if (settings.antigravityAutoModel) {
                    val pickedName = autoPicked?.label ?: settings.antigravitySelectedModelLabel
                    if (pickedName.isNotBlank()) "Auto (Fastest) • $pickedName" else "Auto (Fastest)"
                } else {
                    allModels.firstOrNull { it.id == settings.selectedModelId }?.label
                        ?: settings.antigravitySelectedModelLabel.ifBlank { settings.selectedModelId.ifBlank { "Auto (Fastest)" } }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(boxBg)
                        .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { modelDropdownExpanded = !modelDropdownExpanded }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExpressiveIconBadge(
                                icon = Icons.Outlined.AutoAwesome,
                                isDark = isDark,
                                size = 34.dp,
                                iconSize = 18.dp,
                                selected = true,
                                tint = Color.White
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Model", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
                                Text(
                                    text = activeLabel,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val res = AntigravityHubClient.loadModels(context, forceRefresh = true)
                                        onUpdateSettings { AiFeaturesSettingsStore.load(context) }
                                        res.onFailure {
                                            Toast.makeText(context, it.message ?: "Model refresh failed", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                if (authState.isLoadingModels) {
                                    CircularProgressIndicator(color = AccentSkyBlue, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                } else {
                                    StyledIcon(Icons.Outlined.Refresh, "Refresh models", tint = AccentSkyBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                            StyledIcon(
                                imageVector = if (modelDropdownExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = secondaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        AnimatedVisibility(
                            visible = modelDropdownExpanded,
                            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                            exit = fadeOut(tween(150, easing = FastOutSlowInEasing)) + shrinkVertically(tween(200, easing = FastOutSlowInEasing))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .heightIn(max = 260.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val autoSelected = settings.antigravityAutoModel
                                ModelOptionRow(
                                    label = if (autoPicked != null) "Auto (Fastest) • ${autoPicked.label}" else "Auto (Fastest)",
                                    sub = "Prefers Flash / Lite / Mini models for fast translation",
                                    selected = autoSelected,
                                    isDark = isDark,
                                    primaryText = primaryText,
                                    secondaryText = secondaryText,
                                    onClick = {
                                        onUpdateSettings {
                                            it.copy(
                                                antigravityAutoModel = true,
                                                selectedModelId = autoPicked?.id ?: it.selectedModelId,
                                                antigravitySelectedModelLabel = autoPicked?.label ?: ""
                                            )
                                        }
                                        modelDropdownExpanded = false
                                    }
                                )
                                allModels.forEach { m ->
                                    val selected = !settings.antigravityAutoModel && settings.selectedModelId == m.id
                                    ModelOptionRow(
                                        label = m.label,
                                        sub = if (m.label != m.id) m.id else null,
                                        selected = selected,
                                        isDark = isDark,
                                        primaryText = primaryText,
                                        secondaryText = secondaryText,
                                        onClick = {
                                            onUpdateSettings {
                                                it.copy(
                                                    antigravityAutoModel = false,
                                                    selectedModelId = m.id,
                                                    antigravitySelectedModelLabel = m.label
                                                )
                                            }
                                            modelDropdownExpanded = false
                                        }
                                    )
                                }
                                if (allModels.isEmpty() && !authState.isLoadingModels) {
                                    Text(
                                        text = "No models discovered yet. Tap Refresh to load account models.",
                                        fontSize = 11.5.sp,
                                        color = secondaryText,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // -------- 4. Diagnostics Log (proxy / hub / OAuth messages, sanitized) --------
        if (diagLogs.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showLogs = !showLogs }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Diagnostics (${diagLogs.size})", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = secondaryText)
                    StyledIcon(
                        imageVector = if (showLogs) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = secondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = showLogs) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Color(0xFF0B1020) else Color(0xFFE2E8F0))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        diagLogs.takeLast(25).forEach { ln ->
                            Text(ln, fontSize = 10.sp, lineHeight = 13.sp, color = secondaryText)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelOptionRow(
    label: String,
    sub: String?,
    selected: Boolean,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    onClick: () -> Unit
) {
    val bg = if (selected) AccentSkyBlue.copy(alpha = if (isDark) 0.22f else 0.14f) else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) AccentSkyBlue else primaryText
            )
            if (!sub.isNullOrBlank()) {
                Text(
                    text = sub,
                    fontSize = 10.5.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            StyledIcon(Icons.Outlined.Check, null, tint = AccentSkyBlue, modifier = Modifier.size(18.dp))
        }
    }
}
