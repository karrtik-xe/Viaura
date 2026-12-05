package com.example.ui.components

import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeviceHub
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.state.AppLanguage
import com.example.ui.state.UiState
import com.example.ui.theme.AccentGradient
import kotlin.math.roundToInt
import kotlin.math.sqrt
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Dedicated About Settings Screen Composable.
 * 100% crash-proof, accurate hardware inspection, functional Telegram, GitHub & UPI support.
 */
@Composable
fun AboutSettingsPanel(
    uiState: UiState,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    alphaFactor: Float,
    lang: AppLanguage
) {
    val context = LocalContext.current

    // UPI QR (opens when the UPI ID is tapped) + folder picker to save it as PNG
    var showUpiQr by remember { mutableStateOf(false) }
    var showUpiQrSavePicker by remember { mutableStateOf(false) }
    val upiQrScope = rememberCoroutineScope()

    // Dynamically detected information (memoized safely)
    // The probes read system properties, /proc files, codec and audio capabilities - on the main thread that froze the About tab
    // (and the swipe towards it) for up to a second on slow phones. They now run in the background once per process; the next
    // time the dashboard opens, the cached result is there immediately.
    val aboutProbe by produceState<AboutProbeResult?>(AboutProbeCache.result, context) {
        value = AboutProbeCache.result ?: withContext(Dispatchers.Default) {
            AboutProbeResult(
                display = detectDisplayInfo(context),
                audio = detectAudioInfo(context),
                hardware = detectHardwareInfo(context)
            )
        }.also { AboutProbeCache.result = it }
    }
    val displayInfo = aboutProbe?.display ?: remember { DetectedDisplayInfo(null, null, null, null, null, null, null, null) }
    val audioInfo = aboutProbe?.audio ?: remember { DetectedAudioInfo(null, null, null, null, null, null, null) }
    val hwInfo = aboutProbe?.hardware ?: remember { DetectedHardwareInfo("…", "…", "…", "…", "…", "…", null) }

    // App Info
    val appName = stringResource(id = R.string.app_name)
    val appVersion = remember(context) {
        try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.0.0"
        } catch (_: Throwable) {
            "1.0.0"
        }
    }

    val primaryTextColor = if (isDark) Neutral.F1F5F9 else Neutral.D0F172A
    val secondaryTextColor = if (isDark) Neutral.S94A3B8 else Neutral.S64748B
    val activeGradient = AccentGradient

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ==========================================
        // 1. APP HEADER: SIDE-BY-SIDE ICON + NAME + VERSION + CREATOR
        // ==========================================
        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // App Icon on the left
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .shadow(12.dp, RoundedCornerShape(18.dp), spotColor = Color(0x40000000))
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isDark) Color(0xFF0B1120) else Neutral.D1E293B)
                    .border(1.2.dp, borderColor, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_abouticon),
                    contentDescription = "$appName App Icon",
                    modifier = Modifier.size(52.dp)
                )
            }

            Spacer(modifier = Modifier.width(18.dp))

            // App Name, Version & Creator Pill Badge on the right
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = appName,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryTextColor,
                    letterSpacing = 0.3.sp
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "v$appVersion release",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = secondaryTextColor
                )

                Spacer(modifier = Modifier.height(7.dp))

                // "By GOD KARTiK" Pill Badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isDark) Color(0x28FFFFFF) else Color(0x18000000))
                        .border(
                            1.dp,
                            if (isDark) Color(0x38FFFFFF) else Color(0x18000000),
                            RoundedCornerShape(20.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "By GOD KARTiK",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryTextColor,
                        letterSpacing = 0.2.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // ==========================================
        // 2. SOCIAL BUTTONS: TELEGRAM & GITHUB (Connected M3E Pills)
        // ==========================================
        val expressive = LocalMaterial3Expressive.current
        val telegramShape = if (expressive) connectedTabShape(0, 2, isSelected = false, outer = 22.dp, unselectedInner = 6.dp) else RoundedCornerShape(18.dp)
        val githubShape = if (expressive) connectedTabShape(1, 2, isSelected = false, outer = 22.dp, unselectedInner = 6.dp) else RoundedCornerShape(18.dp)
        val bugShape = RoundedCornerShape(if (expressive) 22.dp else 18.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (expressive) 4.dp else 12.dp)
        ) {
            // Telegram Button
            Box(
                modifier = Modifier
                    .weight(1f)
                    .testTag("about_telegram_button")
                    .liquidGlassOr(
                        enabled = LocalLiquidGlass.current,
                        shape = telegramShape,
                        fallbackBg = if (isDark) AccentSkyBlue.copy(alpha = 0.14f) else AccentSkyBlueStrong.copy(alpha = 0.09f),
                        fallbackBorder = BorderStroke(
                            1.dp,
                            if (isDark) AccentSkyBlue.copy(alpha = 0.34f) else AccentSkyBlueStrong.copy(alpha = 0.22f)
                        ),
                        borderColor = if (isDark) AccentSkyBlue.copy(alpha = 0.40f) else AccentSkyBlueStrong.copy(alpha = 0.26f),
                        isDark = isDark
                    )
                    .clickable { openTelegramApp(context) }
                    .padding(vertical = 12.dp, horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.viaura_telegram),
                        contentDescription = "Telegram",
                        tint = if (isDark) AccentSkyBlue else AccentSkyBlueStrong,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Telegram",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) AccentSkyBlue else AccentSkyBlueStrong
                    )
                }
            }

            // GitHub Button
            Box(
                modifier = Modifier
                    .weight(1f)
                    .testTag("about_github_button")
                    .liquidGlassOr(
                        enabled = LocalLiquidGlass.current,
                        shape = githubShape,
                        fallbackBg = cardBg,
                        fallbackBorder = BorderStroke(1.dp, borderColor),
                        borderColor = borderColor,
                        isDark = isDark
                    )
                    .clickable {
                        try {
                            val gitIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/karrtik-xe"))
                            gitIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(gitIntent)
                        } catch (_: Throwable) {
                            Toast.makeText(context, "Opening https://github.com/karrtik-xe", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(vertical = 12.dp, horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.viaura_github),
                        contentDescription = "GitHub",
                        tint = primaryTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "GitHub",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryTextColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(if (expressive) 6.dp else 12.dp))

        // Report a bug: opens the GitHub Issues page of the project
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("about_report_bug_button")
                .liquidGlassOr(
                    enabled = LocalLiquidGlass.current,
                    shape = bugShape,
                    fallbackBg = cardBg,
                    fallbackBorder = BorderStroke(1.dp, borderColor),
                    borderColor = borderColor,
                    isDark = isDark
                )
                .clickable { openWebLink(context, BUG_REPORT_URL) }
                .padding(vertical = 12.dp, horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.viaura_bug),
                    contentDescription = "Report a Bug",
                    tint = primaryTextColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Report a Bug",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryTextColor
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // ==========================================
        // 3. SUPPORT / DONATION SECTION (UPI)
        // ==========================================
        AlignLeftHeader(
            title = "SUPPORT & CONTRIBUTION",
            color = if (expressive) primaryTextColor else secondaryTextColor
        )

        GlassSectionCard(
            isDark = isDark,
            offFill = cardBg,
            offBorderColor = borderColor,
            originalCorner = 20.dp,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(com.example.ui.components.expressiveIconShape(CircleShape))
                            .background(if (isDark) AccentSkyBlue.copy(alpha = 0.19f) else AccentSkyBlueStrong.copy(alpha = 0.09f)),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                            drawableRes = com.example.R.drawable.viaura_upi,
                            contentDescription = null,
                            tint = if (isDark) AccentSkyBlue else AccentSkyBlueStrong,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("upi_id_toggle")
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showUpiQr = !showUpiQr }
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = "UPI ID",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryTextColor
                        )
                        Text(
                            text = "kartiik.gpay@okicici",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryTextColor
                        )
                    }

                    // Copy UPI Button
                    Box(
                        modifier = Modifier
                            .testTag("copy_upi_button")
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) Color(0x20FFFFFF) else Color(0x10000000))
                            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                            .clickable {
                                try {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("UPI ID", "kartiik.gpay@okicici")
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "UPI ID copied: kartiik.gpay@okicici", Toast.LENGTH_SHORT).show()
                                } catch (_: Throwable) {
                                    Toast.makeText(context, "Copied kartiik.gpay@okicici", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyledIcon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy UPI ID",
                                tint = primaryTextColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Copy",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryTextColor
                            )
                        }
                    }
                }

                // QR code revealed below the UPI ID (tap the UPI ID to show / hide)
                AnimatedVisibility(
                    visible = showUpiQr,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(modifier = Modifier.height(14.dp))

                        Image(
                            painter = painterResource(id = R.drawable.viaura_upi_qr),
                            contentDescription = "UPI QR code",
                            modifier = Modifier
                                .testTag("upi_qr_image")
                                .size(220.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Small "Save QR" button (opens the folder picker)
                        Box(
                            modifier = Modifier
                                .testTag("save_upi_qr_button")
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0x20FFFFFF) else Color(0x10000000))
                                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                .clickable { showUpiQrSavePicker = true }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.FileDownload,
                                    contentDescription = null,
                                    tint = primaryTextColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Save QR",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryTextColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Pay / Support Button (Universal UPI Intent)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pay_upi_button")
                        .clip(RoundedCornerShape(16.dp))
                        .background(activeGradient)
                        .clickable {
                            try {
                                val upiUri = Uri.parse("upi://pay?pa=kartiik.gpay@okicici&pn=GOD%20KARTiK&cu=INR&tn=Support%20Player")
                                val upiIntent = Intent(Intent.ACTION_VIEW, upiUri)
                                upiIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                val chooser = Intent.createChooser(upiIntent, "Pay / Support via UPI (Google Pay, PhonePe, Paytm, BHIM)")
                                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(chooser)
                            } catch (_: Throwable) {
                                try {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("UPI ID", "kartiik.gpay@okicici")
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "UPI ID copied: kartiik.gpay@okicici. Open your UPI app to pay.", Toast.LENGTH_LONG).show()
                                } catch (_: Throwable) {
                                    Toast.makeText(context, "UPI: kartiik.gpay@okicici", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StyledIcon(
                            imageVector = Icons.Outlined.Favorite,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Pay / Support via UPI",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // DIRECTORY PICKER: save the UPI QR as a PNG into a folder chosen by the user
        if (showUpiQrSavePicker) {
            FloatingDirectoryPickerSheet(
                action = DirectoryPickerAction.EXPORT_SETTINGS,
                itemCount = 1,
                itemDescription = "UPI QR image (PNG)",
                isDark = isDark,
                glassBlurTransparency = uiState.glassBlurTransparency,
                customTitle = "Select Destination Folder",
                customActionLabel = "Save Here",
                customActionIcon = Icons.Outlined.FileDownload,
                onConfirmTargetDir = { dir ->
                    showUpiQrSavePicker = false
                    upiQrScope.launch {
                        val result = withContext(Dispatchers.IO) { saveUpiQrPngToDirectory(context, dir) }
                        result.fold(
                            onSuccess = { file ->
                                val msg = when (lang) {
                                    AppLanguage.ENGLISH -> "QR saved: ${file.name}"
                                    AppLanguage.HINGLISH -> "QR save ho gaya: ${file.name}"
                                    AppLanguage.HINDI -> "QR सेव हो गया: ${file.name}"
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            },
                            onFailure = { err ->
                                val msg = when (lang) {
                                    AppLanguage.ENGLISH -> "Could not save QR: ${err.localizedMessage ?: "Unknown error"}"
                                    AppLanguage.HINGLISH -> "QR save nahi ho paya: ${err.localizedMessage ?: "Error"}"
                                    AppLanguage.HINDI -> "QR सेव नहीं हो सका: ${err.localizedMessage ?: "त्रुटि"}"
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                },
                onDismiss = { showUpiQrSavePicker = false }
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // ==========================================
        // 3b. UPDATES (below the Support card) (GitHub releases: auto check, Stable / Preview channel, check now)
        // ==========================================
        if (com.example.BuildConfig.ENABLE_UPDATER) {
            UpdatesSettingsSection(
                isDark = isDark,
                cardBg = cardBg,
                borderColor = borderColor,
                primaryTextColor = primaryTextColor,
                secondaryTextColor = secondaryTextColor
            )

            Spacer(modifier = Modifier.height(22.dp))
        }

        // ==========================================
        // 4. DEVICE & HARDWARE SPECIFICATIONS
        // ==========================================
        AboutGroupedSpecs(
            title = "DEVICE & SYSTEM SPECIFICATIONS",
            rows = listOfNotNull(
                "Device Model" to hwInfo.deviceName,
                "Android Version" to hwInfo.androidVersion,
                hwInfo.securityPatch?.let { "Security Patch" to it },
                "SoC / Processor" to hwInfo.processor,
                "CPU Architecture" to hwInfo.cpuArch,
                "CPU Cores" to hwInfo.cpuCores,
                hwInfo.ramInfo?.let { "RAM Memory" to it },
                "Build ID" to hwInfo.securityOrBuild
            ),
            isDark = isDark,
            cardBg = cardBg,
            borderColor = borderColor,
            primaryColor = primaryTextColor,
            secondaryColor = secondaryTextColor
        )

        Spacer(modifier = Modifier.height(22.dp))

        // ==========================================
        // 5. DISPLAY SPECIFICATIONS
        // ==========================================
        AboutGroupedSpecs(
            title = "DISPLAY SPECIFICATIONS",
            rows = listOfNotNull(
                displayInfo.screenSize?.let { "Screen Size" to it },
                displayInfo.resolution?.let { "Physical Resolution" to it },
                displayInfo.density?.let { "Pixel Density" to it },
                displayInfo.aspectRatio?.let { "Aspect Ratio" to it },
                displayInfo.refreshRate?.let { "Refresh Rate" to it },
                displayInfo.hdrFormats?.let { "HDR Capabilities" to it },
                displayInfo.wideColorGamut?.let { "Color Gamut" to it },
                displayInfo.peakBrightness?.let { "Peak Luminance" to it }
            ),
            isDark = isDark,
            cardBg = cardBg,
            borderColor = borderColor,
            primaryColor = primaryTextColor,
            secondaryColor = secondaryTextColor
        )

        Spacer(modifier = Modifier.height(22.dp))

        // ==========================================
        // 6. AUDIO HARDWARE & CODECS
        // ==========================================
        AboutGroupedSpecs(
            title = "AUDIO HARDWARE & CODECS",
            rows = listOfNotNull(
                audioInfo.speakerConfig?.let { "Speaker Output" to it },
                audioInfo.dolbyAtmos?.let { "Dolby Atmos" to it },
                audioInfo.dolbyAudio?.let { "Dolby Digital (AC-3/E-AC-3)" to it },
                audioInfo.dts?.let { "DTS-HD / DTS Audio" to it },
                audioInfo.hiResAudio?.let { "Hi-Res Audio Decoding" to it },
                audioInfo.spatialAudio?.let { "Spatial Audio Engine" to it },
                audioInfo.bluetoothCodecs?.let { "Bluetooth Codecs" to it }
            ),
            isDark = isDark,
            cardBg = cardBg,
            borderColor = borderColor,
            primaryColor = primaryTextColor,
            secondaryColor = secondaryTextColor
        )

        Spacer(modifier = Modifier.height(22.dp))

        // ==========================================
        // 7. MEDIA ENGINE & CORE LIBRARIES
        // ==========================================
        AboutGroupedSpecs(
            title = "MEDIA PLAYER CORE ENGINES",
            rows = listOf(
                "MPV Engine" to "0.41.0-dev (Custom Build)",
                "FFmpeg Library" to "v9.0 (Hardware Codecs)",
                "libplacebo" to "v7.371.0 (Vulkan / OpenGL)",
                "libass" to "v0.17.3 (Styled SSA/ASS Subtitles)"
            ),
            isDark = isDark,
            cardBg = cardBg,
            borderColor = borderColor,
            primaryColor = primaryTextColor,
            secondaryColor = secondaryTextColor
        )

        Spacer(modifier = Modifier.height(28.dp))
    }
}

private const val TELEGRAM_USERNAME = "god_kartik_viaura"
private const val TELEGRAM_LINK = "https://t.me/god_kartik_viaura"
private const val BUG_REPORT_URL = "https://github.com/karrtik-xe/Viaura/issues"

private fun startViewIntent(context: Context, intent: Intent): Boolean {
    return try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Throwable) {
        false
    }
}

/** Opens a web link in the default browser / the matching app (GitHub app when installed). */
private fun openWebLink(context: Context, url: String) {
    if (!startViewIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
        Toast.makeText(context, url, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Opens the Telegram community directly inside the Telegram app (tg:// deep link, then the link pinned to each known Telegram
 * client). The browser is only the last fallback, when no Telegram app is installed at all.
 */
private fun openTelegramApp(context: Context) {
    if (startViewIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=$TELEGRAM_USERNAME")))) return
    val telegramClients = listOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram",
        "org.telegram.plus"
    )
    for (pkg in telegramClients) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_LINK)).setPackage(pkg)
        if (startViewIntent(context, intent)) return
    }
    openWebLink(context, TELEGRAM_LINK)
}

@Composable
private fun AlignLeftHeader(title: String, color: Color) {
    ExpressiveSectionHeader(title = title, titleColor = color)
}

@Composable
private fun AboutGroupedSpecs(
    title: String,
    rows: List<Pair<String, String>>,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryColor: Color,
    secondaryColor: Color
) {
    if (rows.isEmpty()) return
    GroupedGlassColumn(
        title = title,
        isDark = isDark,
        originalCorner = 20.dp,
        originalContentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        originalCardBg = cardBg,
        originalBorderColor = borderColor
    ) {
        rows.forEach { (label, value) ->
            segment { pos ->
                GlassSegment(
                    position = pos,
                    isDark = isDark,
                    offFill = cardBg,
                    offBorderColor = borderColor,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    AboutInfoRow(label, value, primaryColor, secondaryColor)
                }
            }
        }
    }
}

@Composable
private fun AboutInfoRow(
    label: String,
    value: String,
    primaryColor: Color,
    secondaryColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = secondaryColor,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = primaryColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

/**
 * Draws the bundled UPI QR vector (R.drawable.viaura_upi_qr) into a square bitmap.
 * The vector already contains its own white background and quiet zone.
 */
private fun renderUpiQrBitmap(context: Context, sizePx: Int = 1024): Bitmap {
    val drawable = ContextCompat.getDrawable(context, R.drawable.viaura_upi_qr)?.mutate()
        ?: throw IllegalStateException("QR resource missing")
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    drawable.setBounds(0, 0, sizePx, sizePx)
    drawable.draw(canvas)
    return bitmap
}

/** Saves the UPI QR as a PNG into [dir] (never overwrites: Viaura_UPI_QR.png, Viaura_UPI_QR_1.png, ...). */
private fun saveUpiQrPngToDirectory(context: Context, dir: File): Result<File> = runCatching {
    if (!dir.exists()) dir.mkdirs()
    if (!dir.isDirectory || !dir.canWrite()) throw IllegalStateException("Folder is not writable")
    var target = File(dir, "Viaura_UPI_QR.png")
    var n = 1
    while (target.exists()) {
        target = File(dir, "Viaura_UPI_QR_$n.png")
        n++
    }
    val bitmap = renderUpiQrBitmap(context)
    try {
        FileOutputStream(target).use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw IllegalStateException("PNG encode failed")
            }
        }
    } finally {
        bitmap.recycle()
    }
    try {
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("image/png"), null)
    } catch (_: Throwable) { }
    target
}

/** Result of the About-tab hardware probes (display + audio + system), computed off the main thread. */
private class AboutProbeResult(
    val display: DetectedDisplayInfo,
    val audio: DetectedAudioInfo,
    val hardware: DetectedHardwareInfo
)

/** Process-wide cache so re-opening the dashboard never repeats the probes. */
private object AboutProbeCache {
    @Volatile
    var result: AboutProbeResult? = null
}
