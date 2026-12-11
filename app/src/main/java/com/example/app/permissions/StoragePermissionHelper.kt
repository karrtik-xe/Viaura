package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.i18n.I18n
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.Neutral

/**
 * Returns the version-appropriate runtime media permissions array:
 * - Android 13+ (API 33+): READ_MEDIA_VIDEO and READ_MEDIA_AUDIO
 * - Android 9 and below (API <= 28): READ_EXTERNAL_STORAGE and WRITE_EXTERNAL_STORAGE
 * - Android 10-12 (API 29-32): READ_EXTERNAL_STORAGE
 */
fun getRequiredMediaPermissions(): Array<String> {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO
        )
        Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

/**
 * Android 11+ exposes "All files access" as a special app access setting rather than a
 * normal runtime permission dialog. When granted, the app can enumerate shared storage
 * directly and is no longer dependent on OEM-specific MediaStore indexing gaps.
 */
fun hasAllFilesAccess(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
}

/**
 * Checks for complete media-library access needed by Viaura: both video and audio on
 * Android 13+, legacy shared-storage access on older releases, or All Files Access.
 */
fun hasVideoPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        return Environment.isExternalStorageManager()
    }

    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_EXTERNAL_STORAGE
    ) == PackageManager.PERMISSION_GRANTED
}

/**
 * Checks whether the dedicated runtime Audio media permission is granted on Android 13+
 * (or legacy storage permission on Android 12 and below).
 */
fun hasAudioMediaPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * Checks whether the dedicated runtime Video media permission is granted on Android 13+
 * (or legacy storage permission on Android 12 and below).
 */
fun hasStrictVideoMediaPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_VIDEO
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * Opens standard Application Details Settings so the user can manually enable permissions.
 */
fun openAppSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        Log.e("PermissionHandler", "Failed to open application details settings", e)
    }
}

/**
 * Opens Notification Settings for this app on Android 8+.
 */
fun openNotificationSettings(context: Context) {
    try {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        Log.e("PermissionHandler", "Failed to open notification settings", e)
        openAppSettings(context)
    }
}

/**
 * Launches Android 11+ All Files Access (MANAGE_EXTERNAL_STORAGE) settings page if needed.
 */
fun openAllFilesAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                val fallbackIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
            } catch (err: Exception) {
                Log.e("PermissionHandler", "Failed to launch all files access settings", err)
                openAppSettings(context)
            }
        }
    } else {
        openAppSettings(context)
    }
}

private enum class PermissionStepKind {
    ALL_FILES,
    NOTIFICATIONS,
    MUSIC_AUDIO,
    VIDEOS
}

private data class PermissionStepSpec(
    val kind: PermissionStepKind,
    val title: String,
    val reason: String,
    val icon: ImageVector,
    val drawableRes: Int? = null,
    val skippableAfterGrantHint: Boolean = false
)

@Composable
fun StoragePermissionDialog(
    isDark: Boolean,
    appScale: Float = 75f,
    glassBlurTransparency: Float = 85f,
    onRequestPermissions: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onPermissionGranted: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lang = LocalAppLanguage.current
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    val currentDensity = LocalDensity.current
    val currentAppScale = appScale.coerceIn(1f, 100f)
    val scaleFactor = (0.85f + 0.15f * ((currentAppScale - 1f) / 99f)).coerceIn(0.85f, 1.00f)
    val scaledDensity = remember(currentDensity.density, currentDensity.fontScale, scaleFactor) {
        Density(
            density = currentDensity.density * scaleFactor,
            fontScale = currentDensity.fontScale * scaleFactor
        )
    }

    val steps = remember {
        buildList {
            add(
                PermissionStepSpec(
                    kind = PermissionStepKind.ALL_FILES,
                    title = "All Files Access",
                    reason = "Needed to scan folders across storage, load every subtitle format (.srt, .ass, .ssa, .vtt), and save downloads & backups.",
                    icon = Icons.Outlined.Folder,
                    drawableRes = R.drawable.viaura_folder_with_files,
                    skippableAfterGrantHint = false
                )
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(
                    PermissionStepSpec(
                        kind = PermissionStepKind.NOTIFICATIONS,
                        title = "Notifications",
                        reason = "Needed for download progress & completion alerts and background music playback controls in the notification shade.",
                        icon = Icons.Outlined.NotificationsActive,
                        skippableAfterGrantHint = false
                    )
                )
                add(
                    PermissionStepSpec(
                        kind = PermissionStepKind.MUSIC_AUDIO,
                        title = "Music & Audio",
                        reason = "Allows system media library indexing for offline songs. You can safely skip this once All Files Access is granted.",
                        icon = Icons.Outlined.MusicNote,
                        drawableRes = R.drawable.viaura_audio_track,
                        skippableAfterGrantHint = true
                    )
                )
                add(
                    PermissionStepSpec(
                        kind = PermissionStepKind.VIDEOS,
                        title = "Videos",
                        reason = "Allows system media library indexing for device videos. You can safely skip this once All Files Access is granted.",
                        icon = Icons.Outlined.VideoLibrary,
                        skippableAfterGrantHint = true
                    )
                )
            }
        }
    }

    var currentStepIndex by remember { mutableIntStateOf(0) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var notifAttempted by remember { mutableStateOf(false) }
    var audioAttempted by remember { mutableStateOf(false) }
    var videoAttempted by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val singlePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        refreshTick++
    }

    val legacyMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshTick++
    }

    val allFilesGranted = remember(refreshTick) { hasVideoPermission(context) }
    val notifGranted = remember(refreshTick) { hasNotificationPermission(context) }
    val audioGranted = remember(refreshTick) { hasAudioMediaPermission(context) }
    val videoGranted = remember(refreshTick) { hasStrictVideoMediaPermission(context) }

    val currentStep = steps[currentStepIndex.coerceIn(0, steps.lastIndex)]
    val isCurrentStepGranted = when (currentStep.kind) {
        PermissionStepKind.ALL_FILES -> allFilesGranted
        PermissionStepKind.NOTIFICATIONS -> notifGranted
        PermissionStepKind.MUSIC_AUDIO -> audioGranted
        PermissionStepKind.VIDEOS -> videoGranted
    }

    val alphaRatio = (glassBlurTransparency / 100f).coerceIn(0.10f, 1.0f)
    val pageBackground = if (isDark) Color(0xFF0A0D14) else Color(0xFFF1F5F9)
    val cardBackground = glassPanelColor(isDark, glassBlurTransparency)
    val cardBorder = if (isDark) {
        AccentSkyBlue.copy(alpha = (0.22f + 0.38f * alphaRatio).coerceIn(0.18f, 0.65f))
    } else {
        AccentSkyBlueStrong.copy(alpha = (0.18f + 0.35f * alphaRatio).coerceIn(0.14f, 0.55f))
    }
    val squircleContainerBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(AccentSkyBlue.copy(alpha = 0.28f), Color(0xFF8B5CF6).copy(alpha = 0.32f))
        } else {
            listOf(AccentSkyBlueStrong.copy(alpha = 0.18f), Color(0xFF8B5CF6).copy(alpha = 0.22f))
        }
    )
    val squircleIconTint = if (isDark) Color(0xFFE0F2FE) else AccentSkyBlueStrong
    val grantedGreen = Color(0xFF10B981)

    fun triggerCurrentStepPermission() {
        when (currentStep.kind) {
            PermissionStepKind.ALL_FILES -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    openAllFilesAccessSettings(context)
                } else {
                    legacyMediaLauncher.launch(getRequiredMediaPermissions())
                }
            }
            PermissionStepKind.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (!notifAttempted) {
                        notifAttempted = true
                        singlePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openNotificationSettings(context)
                    }
                }
            }
            PermissionStepKind.MUSIC_AUDIO -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (!audioAttempted) {
                        audioAttempted = true
                        singlePermLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
                    } else {
                        openAppSettings(context)
                    }
                } else {
                    legacyMediaLauncher.launch(getRequiredMediaPermissions())
                }
            }
            PermissionStepKind.VIDEOS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (!videoAttempted) {
                        videoAttempted = true
                        singlePermLauncher.launch(Manifest.permission.READ_MEDIA_VIDEO)
                    } else {
                        openAppSettings(context)
                    }
                } else {
                    legacyMediaLauncher.launch(getRequiredMediaPermissions())
                }
            }
        }
    }

    fun finishFlow() {
        if (hasVideoPermission(context)) {
            onPermissionGranted()
        } else {
            onDismiss()
        }
    }

    fun advanceOrFinish() {
        if (currentStepIndex < steps.lastIndex) {
            currentStepIndex++
        } else {
            finishFlow()
        }
    }

    BackHandler {
        if (currentStepIndex > 0) {
            currentStepIndex--
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        CompositionLocalProvider(LocalDensity provides scaledDensity) {
            val view = LocalView.current
            DisposableEffect(view, isDark) {
                configureEdgeToEdgeDialogWindow(
                    view = view,
                    isLightStatusBars = !isDark,
                    isLightNavBars = !isDark
                )
                val window = (view as? DialogWindowProvider)?.window
                window?.statusBarColor = android.graphics.Color.TRANSPARENT
                window?.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && window != null) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                onDispose {}
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(pageBackground)
            ) {
                // Soft Liquid Glass ambient radial glow behind content
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    AccentSkyBlue.copy(alpha = if (isDark) 0.14f else 0.16f),
                                    Color(0xFF8B5CF6).copy(alpha = if (isDark) 0.08f else 0.08f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    // Top stepped dot indicators (active step expands into pill)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        steps.forEachIndexed { idx, _ ->
                            val isActive = idx == currentStepIndex
                            val dotWidth by animateDpAsState(
                                targetValue = if (isActive) 28.dp else 7.dp,
                                animationSpec = tween(220),
                                label = "perm_step_dot_w"
                            )
                            val dotColor by animateColorAsState(
                                targetValue = when {
                                    isActive -> AccentSkyBlue
                                    idx < currentStepIndex -> AccentSkyBlue.copy(alpha = 0.55f)
                                    else -> secondaryText.copy(alpha = 0.28f)
                                },
                                label = "perm_step_dot_c"
                            )
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .width(dotWidth)
                                    .height(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        }
                    }

                    // Middle scrollable content
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        AnimatedContent(
                            targetState = currentStepIndex,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "perm_step_content"
                        ) { animIdx ->
                            val step = steps[animIdx.coerceIn(0, steps.lastIndex)]
                            val stepGranted = when (step.kind) {
                                PermissionStepKind.ALL_FILES -> allFilesGranted
                                PermissionStepKind.NOTIFICATIONS -> notifGranted
                                PermissionStepKind.MUSIC_AUDIO -> audioGranted
                                PermissionStepKind.VIDEOS -> videoGranted
                            }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                // Material 3 Squircle icon badge
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(squircleContainerBrush)
                                        .border(1.dp, cardBorder, RoundedCornerShape(22.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (step.drawableRes != null) {
                                        StyledIcon(
                                            drawableRes = step.drawableRes,
                                            contentDescription = null,
                                            tint = squircleIconTint,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = step.icon,
                                            contentDescription = null,
                                            tint = squircleIconTint,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(20.dp))

                                Text(
                                    text = "${animIdx + 1}/${steps.size}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AccentSkyBlue
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                Text(
                                    text = I18n.t(lang, "App Permissions"),
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryText
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = I18n.t(
                                        lang,
                                        "Configure permissions to enable offline playback, subtitles & downloads, or skip directly to browse Vitube online."
                                    ),
                                    fontSize = 14.5.sp,
                                    color = secondaryText,
                                    lineHeight = 20.5.sp
                                )

                                Spacer(modifier = Modifier.height(28.dp))

                                // Tappable Liquid Glass Permission Card
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(cardBackground)
                                        .glassCardBorder(
                                            1.dp,
                                            if (stepGranted) grantedGreen.copy(alpha = 0.55f) else cardBorder,
                                            RoundedCornerShape(22.dp),
                                            isDark
                                        )
                                        .clickable { triggerCurrentStepPermission() }
                                        .padding(18.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Card M3 Squircle icon
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (stepGranted) grantedGreen.copy(alpha = 0.20f)
                                                else AccentSkyBlue.copy(alpha = if (isDark) 0.20f else 0.14f)
                                            )
                                            .border(
                                                1.dp,
                                                if (stepGranted) grantedGreen.copy(alpha = 0.45f) else cardBorder,
                                                RoundedCornerShape(14.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (step.drawableRes != null) {
                                            StyledIcon(
                                                drawableRes = step.drawableRes,
                                                contentDescription = null,
                                                tint = if (stepGranted) grantedGreen else squircleIconTint,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = step.icon,
                                                contentDescription = null,
                                                tint = if (stepGranted) grantedGreen else squircleIconTint,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = I18n.t(lang, step.title),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = primaryText
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = I18n.t(lang, step.reason),
                                            fontSize = 13.sp,
                                            color = secondaryText,
                                            lineHeight = 18.sp
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = when {
                                                stepGranted -> I18n.t(lang, "Permission granted ✓")
                                                step.skippableAfterGrantHint && allFilesGranted ->
                                                    I18n.t(lang, "Optional · Tap to grant or Skip below")
                                                else -> I18n.t(lang, "Tap to grant permission")
                                            },
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (stepGranted) grantedGreen else AccentSkyBlue
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Icon(
                                        imageVector = if (stepGranted) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = if (stepGranted) grantedGreen else secondaryText,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bottom bar: Skip (left) + Next -> / Finish (right, enabled only after permission granted)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val skipLabel = when {
                            currentStep.kind == PermissionStepKind.ALL_FILES && !allFilesGranted ->
                                I18n.t(lang, "Skip to Vitube")
                            else -> I18n.t(lang, "Skip")
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (currentStep.kind == PermissionStepKind.ALL_FILES && !allFilesGranted) {
                                        onDismiss()
                                    } else {
                                        advanceOrFinish()
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = skipLabel,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentSkyBlue
                            )
                        }

                        val isLastStep = currentStepIndex == steps.lastIndex
                        val nextLabel = if (isLastStep) I18n.t(lang, "Finish") else I18n.t(lang, "Next")
                        val nextPillBg = if (isCurrentStepGranted) {
                            AccentGradient
                        } else {
                            val mutedColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
                            Brush.linearGradient(listOf(mutedColor, mutedColor))
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(nextPillBg)
                                .border(
                                    width = 1.dp,
                                    color = if (isCurrentStepGranted) Color.Transparent else cardBorder.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(50)
                                )
                                .clickable(
                                    enabled = isCurrentStepGranted,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    advanceOrFinish()
                                }
                                .padding(horizontal = 32.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = nextLabel,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrentStepGranted) Color.White else secondaryText.copy(alpha = 0.55f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = if (isCurrentStepGranted) Color.White else secondaryText.copy(alpha = 0.55f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Checks if notification permission is granted on Android 13+ (API 33+).
 * Returns true automatically on API < 33.
 */
fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

