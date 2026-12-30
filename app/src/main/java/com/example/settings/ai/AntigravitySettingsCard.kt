package com.example.ui.components

import kotlin.math.roundToInt
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.Instant
import androidx.compose.foundation.shape.CircleShape
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ai.*
import com.example.ui.i18n.Text
import com.example.ui.theme.*

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun megabytes(bytes: Long) = "%.1f MB".format(bytes / 1048576.0)

@Composable
private fun HeaderRow(
    icon: Int,
    title: String,
    subtitle: String,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    selected: Boolean = false,
    trailing: Int? = null,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ExpressiveIconBadge(
            drawableRes = icon, isDark = isDark, size = 38.dp, iconSize = 19.dp,
            selected = selected, tint = if (selected) Color.White else AccentSkyBlue
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, fontSize = 12.sp, color = secondaryText, lineHeight = 16.sp)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            StyledIcon(drawableRes = trailing, contentDescription = null, tint = secondaryText, modifier = Modifier.size(20.dp))
        }
    }
}

/** CLI download / update / remove, plus Google sign-in. */
@Composable
internal fun AntigravitySetupSection(
    settings: AiFeaturesSettings,
    isDark: Boolean,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color
) {
    val context = LocalContext.current
    val cli by AntigravityCliManager.state.collectAsState()
    val ui by AntigravityHubClient.ui.collectAsState()
    var pasteOpen by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }
    val owner = LocalLifecycleOwner.current

    DisposableEffect(owner) {
        AntigravityCliManager.refresh(context)
        AntigravityHubClient.attach(context.findActivity())
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                AntigravityHubClient.attach(context.findActivity())
                AntigravityHubClient.refreshOnResume(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    @Composable
    fun Action(label: String, icon: Int, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
        OutlinedActionButton(
            label = label, drawableRes = icon, isDark = isDark, borderColor = borderColor,
            primaryText = primaryText, modifier = modifier, onClick = onClick
        )
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val installed = settings.hasAntigravityCli
        HeaderRow(
            icon = if (installed) R.drawable.viaura_check_circle else R.drawable.viaura_cpu,
            title = "Antigravity Setup",
            subtitle = when (val s = cli) {
                is AntigravityCliState.UnsupportedAbi -> "Unsupported device: Antigravity needs arm64-v8a"
                is AntigravityCliState.Checking -> "Checking..."
                is AntigravityCliState.Downloading -> "Downloading ${s.version}: ${megabytes(s.downloadedBytes)}" +
                    if (s.totalBytes > 0) " / ${megabytes(s.totalBytes)}" else ""
                is AntigravityCliState.Verifying -> "Verifying checksum..."
                is AntigravityCliState.Installing -> "Installing..."
                is AntigravityCliState.Installed -> "Installed ${s.version} (${megabytes(s.sizeBytes)})"
                is AntigravityCliState.Error -> s.message
                is AntigravityCliState.NotInstalled -> "CLI is downloaded only when you ask for it"
            },
            isDark = isDark, primaryText = primaryText, secondaryText = secondaryText, selected = installed
        )

        val s = cli
        when {
            s is AntigravityCliState.UnsupportedAbi -> Unit
            s is AntigravityCliState.Checking || s is AntigravityCliState.Downloading ||
                s is AntigravityCliState.Verifying || s is AntigravityCliState.Installing -> {
                if (s is AntigravityCliState.Downloading && s.totalBytes > 0) {
                    LinearProgressIndicator(
                        progress = { s.downloadedBytes.toFloat() / s.totalBytes },
                        modifier = Modifier.fillMaxWidth(), color = AccentSkyBlue
                    )
                } else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentSkyBlue)
                Action("Cancel", R.drawable.viaura_close_circle) { AntigravityCliManager.cancel(context) }
            }
            !installed -> Action("Download & Install", R.drawable.viaura_download_minimalistic) {
                AntigravityCliManager.install(context)
            }
            else -> {
                val latest = (s as? AntigravityCliState.Installed)?.latestVersion
                val hasUpdate = latest != null && latest != (s as AntigravityCliState.Installed).version
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hasUpdate) {
                        Action("Update $latest", R.drawable.viaura_updates, Modifier.weight(1f)) {
                            AntigravityCliManager.install(context)
                        }
                    } else {
                        Action("Check Update", R.drawable.viaura_refresh, Modifier.weight(1f)) {
                            AntigravityCliManager.checkUpdate(context)
                        }
                    }
                    Action("Remove CLI", R.drawable.viaura_trash_bin_2, Modifier.weight(1f)) {
                        AntigravityCliManager.remove(context)
                    }
                }
            }
        }

        if (installed) {
            HeaderRow(
                icon = R.drawable.viaura_user,
                title = "Google Account",
                subtitle = if (settings.isAntigravityConnected) {
                    listOf(settings.antigravityName, settings.antigravityEmail, settings.antigravityTier)
                        .filter { it.isNotBlank() }.joinToString("\n").ifBlank { "Signed in" }
                } else if (ui.signingIn) "Waiting for sign-in..." else "Not signed in",
                isDark = isDark, primaryText = primaryText, secondaryText = secondaryText,
                selected = settings.isAntigravityConnected
            )
            when {
                ui.signingIn -> {
                    CircularProgressIndicator(
                        color = AccentSkyBlue, strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp).align(Alignment.CenterHorizontally)
                    )
                    if (ui.loginUrl.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Action("Open in Chrome", R.drawable.viaura_open_external, Modifier.weight(1f)) {
                                AntigravityHubClient.openInBrowser(context, ui.loginUrl)
                            }
                            Action("Copy Link", R.drawable.viaura_copy, Modifier.weight(1f)) {
                                context.getSystemService(ClipboardManager::class.java)
                                    .setPrimaryClip(ClipData.newPlainText("Antigravity sign-in", ui.loginUrl))
                                Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    Action("Cancel Sign-In", R.drawable.viaura_close_circle) { AntigravityHubClient.cancelSignIn() }
                    HeaderRow(
                        icon = R.drawable.viaura_link, title = "Paste redirect link",
                        subtitle = "If the browser stops at a http://localhost:... page",
                        isDark = isDark, primaryText = primaryText, secondaryText = secondaryText,
                        trailing = if (pasteOpen) R.drawable.viaura_list_arrow_up else R.drawable.viaura_list_arrow_down,
                        onClick = { pasteOpen = !pasteOpen }
                    )
                    AnimatedVisibility(visible = pasteOpen) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ViauraOutlinedTextField(
                                value = pasted, onValueChange = { pasted = it }, label = "Redirect link",
                                isDark = isDark, cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()
                            )
                            Action("Paste & Continue", R.drawable.viaura_paste) {
                                if (pasted.isBlank()) {
                                    pasted = context.getSystemService(ClipboardManager::class.java)
                                        .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                }
                                AntigravityHubClient.forwardCallbackUrl(context, pasted)
                            }
                        }
                    }
                }
                settings.isAntigravityConnected -> Action("Sign Out", R.drawable.viaura_logout) {
                    AntigravityHubClient.signOut(context)
                }
                else -> Action("Sign in with Google", R.drawable.viaura_login) {
                    AntigravityHubClient.attach(context.findActivity())
                    AntigravityHubClient.signIn(context)
                }
            }
        }

        listOf(ui.error, ui.diagnostics).filter { it.isNotBlank() }.forEach { message ->
            Row(verticalAlignment = Alignment.Top) {
                StyledIcon(
                    drawableRes = R.drawable.viaura_close_circle, contentDescription = null,
                    tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(message, fontSize = 12.sp, color = Color(0xFFEF4444))
            }
        }
    }
}

/** Thin single account quota usage line shown once under the Model header. */
@Composable
private fun UsageLine(model: AntigravityModel, textColor: Color, showReset: Boolean = false) {
    val used = model.used ?: return
    val reset = remember(model.resetTime) {
        runCatching {
            DateTimeFormatter.ofPattern("d MMM, h:mm a").withZone(ZoneId.systemDefault())
                .format(Instant.parse(model.resetTime))
        }.getOrNull()
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(textColor.copy(alpha = 0.18f))) {
            Box(
                Modifier.fillMaxWidth(used).fillMaxHeight()
                    .background(if (used > 0.9f) Color(0xFFEF4444) else AccentSkyBlue)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            "Account usage: ${(used * 100).roundToInt()}% used" + if (showReset && reset != null) " · resets $reset" else "",
            fontSize = 10.5.sp, color = textColor
        )
    }
}

/** Full-width expandable model list. */
@Composable
internal fun AntigravityModelSection(
    settings: AiFeaturesSettings,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    val ui by AntigravityHubClient.ui.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    // force on every open so the single account usage line is current
    LaunchedEffect(Unit) { AntigravityHubClient.ensureModelsLoaded(context, force = true) }

    val chosen = ui.models.firstOrNull { it.id == settings.selectedModelId }
    val auto = "Auto (Fastest)" + (AntigravityHubClient.pickFastestModel(ui.models)?.let { " - ${it.label}" } ?: "")
    // Show ONLY ONE total account usage line (not per-model bars on every row)
    val accountQuota = remember(ui.models, chosen?.id) {
        ui.models.filter { it.used != null }.maxByOrNull { it.used ?: 0f }
            ?: chosen ?: AntigravityHubClient.pickFastestModel(ui.models)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        HeaderRow(
            icon = R.drawable.viaura_cpu,
            title = "Model",
            subtitle = if (ui.loadingModels) "Loading models..." else chosen?.label ?: auto,
            isDark = isDark, primaryText = primaryText, secondaryText = secondaryText,
            trailing = if (expanded) R.drawable.viaura_list_arrow_up else R.drawable.viaura_list_arrow_down,
            onClick = { expanded = !expanded }
        )
        accountQuota?.let { UsageLine(it, secondaryText, showReset = true) }
        AnimatedVisibility(visible = expanded) {
            Column {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                    items(listOf(AntigravityModel("", auto)) + ui.models, key = { it.id }) { model ->
                        val selected = model.id == (chosen?.id ?: "")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) AccentSkyBlue.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable { onSelect(model.id); expanded = false }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                model.label, fontSize = 13.sp, modifier = Modifier.weight(1f),
                                color = if (selected) AccentSkyBlue else primaryText,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                            if (selected) {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_check_circle, contentDescription = null,
                                    tint = AccentSkyBlue, modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedActionButton(
                    label = "Refresh", drawableRes = R.drawable.viaura_refresh, isDark = isDark,
                    borderColor = secondaryText.copy(alpha = 0.3f), primaryText = primaryText,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { AntigravityHubClient.ensureModelsLoaded(context, force = true) }
                )
            }
        }
    }
}
