package com.example.ui.components

import android.content.Context
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import com.example.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.state.AdvancedEngineSettings
import com.example.ui.state.AppLanguage
import com.example.ui.state.UiState
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun tr(lang: AppLanguage, en: String, hinglish: String, hindi: String): String = when (lang) {
    AppLanguage.ENGLISH -> en
    AppLanguage.HINGLISH -> hinglish
    AppLanguage.HINDI -> hindi
}

private fun megabytes(bytes: Long): String = if (bytes < 1024 * 1024) "${bytes / 1024} KB" else "%.1f MB".format(bytes / 1048576.0)

/**
 * Settings Dashboard > Advanced: auto backup, xe configuration (xe.conf, input.conf), scripts, data & cache, logging.
 * Every option here is wired to the real engine: see [AdvancedEngineSettings].
 */
@Composable
fun AdvancedEngineSections(
    uiState: UiState,
    isDark: Boolean,
    cardBg: Color,
    borderColor: Color,
    lang: AppLanguage
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary

    var autoBackup by remember { mutableStateOf(AdvancedEngineSettings.autoBackupEnabled(context)) }
    var backupDir by remember { mutableStateOf(AdvancedEngineSettings.autoBackupDir(context)) }
    var lastBackup by remember { mutableStateOf(AdvancedEngineSettings.lastAutoBackupTime(context)) }
    var showBackupPicker by remember { mutableStateOf(false) }

    var recent by remember { mutableStateOf(AdvancedEngineSettings.recentlyPlayedEnabled(context)) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    var verbose by remember { mutableStateOf(AdvancedEngineSettings.verboseLogging(context)) }
    var logMb by remember { mutableStateOf(AdvancedEngineSettings.logSizeMb(context).toFloat()) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    val nextVideo = tr(lang, "Takes effect from the next video you open.", "Agli video khologe tab se lagu hoga.", "अगला वीडियो खोलने पर लागू होगा।")

    val transparency = LocalPanelTransparency.current

    Column(modifier = Modifier.fillMaxWidth()) {
        // ---------------- AUTO BACKUP ----------------
        Spacer(Modifier.height(20.dp))
        GroupedGlassColumn(
            title = tr(lang, "AUTOMATIC BACKUP", "AUTOMATIC BACKUP", "स्वचालित बैकअप"),
            isDark = isDark,
            originalCorner = 28.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                EngineSwitchRow(
                    position = pos,
                    icon = Icons.Outlined.Backup,
                    title = tr(lang, "Auto backup", "Auto backup", "ऑटो बैकअप"),
                    subtitle = when {
                        backupDir.isBlank() -> tr(lang, "Choose a backup folder first", "Pehle backup folder chuno", "पहले बैकअप फ़ोल्डर चुनें")
                        lastBackup > 0L -> tr(lang, "Last backup: ", "Last backup: ", "आख़िरी बैकअप: ") +
                            android.text.format.DateUtils.getRelativeTimeSpanString(lastBackup)
                        else -> tr(lang, "Settings are saved to the folder after every change", "Har change ke baad settings folder mein save hoti hain", "हर बदलाव के बाद सेटिंग्स फ़ोल्डर में सुरक्षित होती हैं")
                    },
                    checked = autoBackup,
                    enabled = backupDir.isNotBlank(),
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onChange = { on ->
                        autoBackup = on
                        AdvancedEngineSettings.setAutoBackupEnabled(context, on)
                        if (on) scope.launch {
                            val r = withContext(Dispatchers.IO) { AdvancedEngineSettings.runAutoBackup(context, uiState) }
                            lastBackup = AdvancedEngineSettings.lastAutoBackupTime(context)
                            r.onFailure { toast(it.localizedMessage ?: "Backup failed") }
                        }
                    }
                )
            }
            segment { pos ->
                EngineActionRow(
                    position = pos,
                    icon = Icons.Outlined.FolderOpen,
                    title = tr(lang, "Backup folder", "Backup folder", "बैकअप फ़ोल्डर"),
                    subtitle = backupDir.ifBlank { tr(lang, "Not chosen", "Chuna nahi hai", "चुना नहीं गया") },
                    actionLabel = tr(lang, "Choose", "Chuno", "चुनें"),
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onClick = { showBackupPicker = true }
                )
            }
            segment(visible = backupDir.isNotBlank()) { pos ->
                EngineActionRow(
                    position = pos,
                    icon = Icons.Outlined.Delete,
                    title = tr(lang, "Clear backup folder", "Backup folder hatao", "बैकअप फ़ोल्डर हटाएँ"),
                    subtitle = tr(lang, "Auto backup stops until a folder is chosen again", "Folder dobara chunne tak auto backup band", "फ़ोल्डर दोबारा चुनने तक ऑटो बैकअप बंद"),
                    actionLabel = tr(lang, "Clear", "Hatao", "हटाएँ"),
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onClick = {
                        AdvancedEngineSettings.setAutoBackupDir(context, "")
                        AdvancedEngineSettings.setAutoBackupEnabled(context, false)
                        backupDir = ""; autoBackup = false
                    }
                )
            }
        }

        // ---------------- DATA & CACHE ----------------
        Spacer(Modifier.height(20.dp))
        GroupedGlassColumn(
            title = tr(lang, "DATA & CACHE", "DATA & CACHE", "डेटा और कैश"),
            isDark = isDark,
            originalCorner = 28.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                EngineSwitchRow(
                    position = pos,
                    icon = Icons.Outlined.History,
                    iconRes = R.drawable.viaura_history,
                    title = tr(lang, "Recently played", "Recently played", "हाल ही में चलाए गए"),
                    subtitle = tr(lang, "When OFF no history and no resume position is saved", "OFF ho to history aur resume position save nahi hoti", "बंद होने पर हिस्ट्री और रिज़्यूम पोज़िशन सहेजी नहीं जाती"),
                    checked = recent,
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onChange = { recent = it; AdvancedEngineSettings.setRecentlyPlayedEnabled(context, it) }
                )
            }
            segment { pos ->
                EngineActionRow(
                    position = pos,
                    icon = Icons.Outlined.DeleteSweep,
                    iconRes = R.drawable.viaura_broom,
                    title = tr(lang, "Clear playback history", "Playback history clear karo", "प्लेबैक हिस्ट्री साफ़ करें"),
                    subtitle = tr(lang, "Removes recents and all resume positions", "Recents aur saari resume positions hat jaati hain", "रीसेंट्स और सभी रिज़्यूम पोज़िशन हट जाती हैं"),
                    actionLabel = tr(lang, "Clear", "Clear", "साफ़ करें"),
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onClick = { confirmClearHistory = true }
                )
            }
            segment { pos ->
                EngineActionRow(
                    position = pos,
                    icon = Icons.Outlined.Image,
                    iconRes = R.drawable.viaura_gallery,
                    title = tr(lang, "Clear thumbnail cache", "Thumbnail cache clear karo", "थंबनेल कैश साफ़ करें"),
                    subtitle = tr(lang, "Thumbnails are made again when needed", "Thumbnails zarurat par dobara ban jaate hain", "थंबनेल ज़रूरत पड़ने पर फिर बन जाते हैं"),
                    actionLabel = tr(lang, "Clear", "Clear", "साफ़ करें"),
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onClick = {
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) { AdvancedEngineSettings.clearThumbnailCache(context) }
                            toast(tr(lang, "Thumbnail cache cleared (${megabytes(freed)})", "Thumbnail cache clear ho gaya (${megabytes(freed)})", "थंबनेल कैश साफ़ हुआ (${megabytes(freed)})"))
                        }
                    }
                )
            }
            segment { pos ->
                EngineActionRow(
                    position = pos,
                    icon = Icons.Outlined.TextFields,
                    iconRes = R.drawable.viaura_text,
                    title = tr(lang, "Clear fonts cache", "Fonts cache clear karo", "फ़ॉन्ट कैश साफ़ करें"),
                    subtitle = tr(lang, "Your own fonts are kept; the font index is rebuilt", "Aapke apne fonts bache rehte hain; font index dobara banta hai", "आपके अपने फ़ॉन्ट्स बने रहते हैं; फ़ॉन्ट इंडेक्स दोबारा बनता है"),
                    actionLabel = tr(lang, "Clear", "Clear", "साफ़ करें"),
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onClick = {
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) { AdvancedEngineSettings.clearFontsCache(context) }
                            toast(tr(lang, "Fonts cache cleared (${megabytes(freed)})", "Fonts cache clear ho gaya (${megabytes(freed)})", "फ़ॉन्ट कैश साफ़ हुआ (${megabytes(freed)})"))
                        }
                    }
                )
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, transparency = transparency, offFill = cardBg, offBorderColor = borderColor) {
                    AiMangaTranslateCacheSection(isDark, primaryText, secondaryText, borderColor)
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, transparency = transparency, offFill = cardBg, offBorderColor = borderColor) {
                    AiSubtitleTranslateCacheSection(isDark, primaryText, secondaryText, borderColor)
                }
            }
            segment { pos ->
                GlassSegment(position = pos, isDark = isDark, transparency = transparency, offFill = cardBg, offBorderColor = borderColor) {
                    GeneratedSubtitleCacheSection(isDark, primaryText, secondaryText, borderColor)
                }
            }
        }

        // ---------------- LOGGING ----------------
        Spacer(Modifier.height(20.dp))
        GroupedGlassColumn(
            title = tr(lang, "LOGGING", "LOGGING", "लॉगिंग"),
            isDark = isDark,
            originalCorner = 28.dp,
            originalContentPadding = PaddingValues(16.dp),
            originalCardBg = cardBg,
            originalBorderColor = borderColor
        ) {
            segment { pos ->
                EngineSwitchRow(
                    position = pos,
                    icon = Icons.Outlined.BugReport,
                    iconRes = R.drawable.viaura_bug,
                    title = tr(lang, "Verbose logging", "Verbose logging", "विस्तृत लॉगिंग"),
                    subtitle = tr(lang, "Player engine writes extra detail into the log", "Player log mein extra detail likhta hai", "प्लेयर लॉग में अतिरिक्त विवरण लिखता है"),
                    checked = verbose,
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onChange = { verbose = it; AdvancedEngineSettings.setVerboseLogging(context, it); toast(nextVideo) }
                )
            }
            segment { pos ->
                GlassSegment(
                    position = pos,
                    isDark = isDark,
                    transparency = transparency,
                    offFill = cardBg,
                    offBorderColor = borderColor
                ) {
                    Text(
                        text = tr(lang, "Debug log size: ", "Debug log size: ", "डिबग लॉग आकार: ") + "${logMb.toInt()} MB",
                        fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = primaryText
                    )
                    ViauraSlider(
                        value = logMb,
                        onValueChange = { logMb = it },
                        valueRange = 1f..20f,
                        steps = 18,
                        onValueChangeFinished = { AdvancedEngineSettings.setLogSizeMb(context, logMb.toInt()) }
                    )
                }
            }
            segment { pos ->
                EngineActionRow(
                    position = pos,
                    icon = Icons.Outlined.FileDownload,
                    iconRes = R.drawable.viaura_download_minimalistic,
                    title = tr(lang, "Dump logs", "Logs save karo", "लॉग सहेजें"),
                    subtitle = tr(lang, "Saves the latest log to Downloads/Viaura", "Latest log Downloads/Viaura mein save hota hai", "ताज़ा लॉग Downloads/Viaura में सहेजा जाता है"),
                    actionLabel = tr(lang, "Save", "Save", "सहेजें"),
                    isDark = isDark, transparency = transparency, cardBg = cardBg, borderColor = borderColor,
                    primaryText = primaryText, secondaryText = secondaryText,
                    onClick = {
                        scope.launch {
                            val name = withContext(Dispatchers.IO) { AdvancedEngineSettings.dumpLogs(context) }
                            toast(
                                if (name != null) tr(lang, "Saved: Downloads/Viaura/$name", "Save hua: Downloads/Viaura/$name", "सहेजा गया: Downloads/Viaura/$name")
                                else tr(lang, "Could not save the log", "Log save nahi ho paya", "लॉग सहेजा नहीं जा सका")
                            )
                        }
                    }
                )
            }
        }
    }

    // ---------------- dialogs ----------------
    if (showBackupPicker) {
        FloatingDirectoryPickerSheet(
            action = DirectoryPickerAction.EXPORT_SETTINGS,
            itemCount = 1,
            itemDescription = "Settings XML",
            initialPath = backupDir.ifBlank { null },
            isDark = isDark,
            glassBlurTransparency = uiState.glassBlurTransparency,
            customTitle = tr(lang, "Select backup folder", "Backup folder chuno", "बैकअप फ़ोल्डर चुनें"),
            customActionLabel = tr(lang, "Use this folder", "Yeh folder use karo", "यही फ़ोल्डर इस्तेमाल करें"),
            customActionIcon = Icons.Outlined.FolderOpen,
            onConfirmTargetDir = { dir ->
                showBackupPicker = false
                AdvancedEngineSettings.setAutoBackupDir(context, dir.absolutePath)
                backupDir = dir.absolutePath
                if (autoBackup) scope.launch {
                    withContext(Dispatchers.IO) { AdvancedEngineSettings.runAutoBackup(context, uiState) }
                    lastBackup = AdvancedEngineSettings.lastAutoBackupTime(context)
                }
            },
            onDismiss = { showBackupPicker = false }
        )
    }

    if (confirmClearHistory) {
        ConfirmGlassDialog(
            title = tr(lang, "Clear playback history?", "Playback history clear karein?", "प्लेबैक हिस्ट्री साफ़ करें?"),
            message = tr(lang, "Recently played and all resume positions will be removed.", "Recently played aur saari resume positions hat jayengi.", "रीसेंटली प्लेड और सभी रिज़्यूम पोज़िशन हट जाएँगी।"),
            confirmLabel = tr(lang, "Clear", "Clear", "साफ़ करें"),
            cancelLabel = tr(lang, "Cancel", "Cancel", "रद्द करें"),
            isDark = isDark,
            onConfirm = {
                confirmClearHistory = false
                AdvancedEngineSettings.clearPlaybackHistory(context)
                toast(tr(lang, "Playback history cleared", "Playback history clear ho gayi", "प्लेबैक हिस्ट्री साफ़ हुई"))
            },
            onDismiss = { confirmClearHistory = false }
        )
    }
}

// ============================================================================================================
// dialogs
// ============================================================================================================

/**
 * The surface of every popup of this page: exactly the background of the Settings dashboard behind it.
 * Liquid Glass ON  = the same frosted liquid-glass panel; OFF = the normal panel colour of the dashboard.
 */
@Composable
private fun EngineGlassSurface(isDark: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(32.dp)
    val transparency = LocalPanelTransparency.current
    val border = if (isDark) DarkGlassBorder else LightGlassBorder
    Box(
        modifier = modifier.liquidGlassOr(shape, isDark, transparency, elevation = 24.dp) {
            this
                .shadow(
                    elevation = 18.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.22f),
                    spotColor = Color.Black.copy(alpha = 0.30f)
                )
                .clip(shape)
                .background(glassPanelColor(isDark, transparency))
                .border(1.2.dp, border, shape)
        },
        content = content
    )
}

@Composable
private fun EngineDialogButton(label: String, filled: Boolean, secondary: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .then(if (filled) Modifier.background(AccentGradient, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = if (filled) Color.White else secondary)
    }
}

@Composable
private fun ConfirmGlassDialog(
    title: String, message: String, confirmLabel: String, cancelLabel: String, isDark: Boolean,
    onConfirm: () -> Unit, onDismiss: () -> Unit
) {
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    LiquidGlassDialog(isDark = isDark, onDismissRequest = onDismiss) {
        EngineGlassSurface(isDark, Modifier.fillMaxWidth().widthIn(max = 380.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 22.dp)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = primary)
                Spacer(Modifier.height(8.dp))
                Text(message, fontSize = 13.sp, color = secondary, lineHeight = 18.sp)
                Spacer(Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    EngineDialogButton(cancelLabel, false, secondary, onDismiss)
                    Spacer(Modifier.width(6.dp))
                    EngineDialogButton(confirmLabel, true, secondary, onConfirm)
                }
            }
        }
    }
}

// ============================================================================================================
// small building blocks
// ============================================================================================================

@Composable
private fun EngineIcon(icon: ImageVector, isDark: Boolean, iconRes: Int? = null) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(expressiveIconShape(androidx.compose.foundation.shape.CircleShape))
            .background(if (isDark) AccentSkyBlue.copy(alpha = 0.19f) else AccentSkyBlueStrong.copy(alpha = 0.09f)),
        contentAlignment = Alignment.Center
    ) {
        if (iconRes != null) {
            StyledIcon(
                drawableRes = iconRes,
                contentDescription = null,
                tint = if (isDark) AccentSkyBlue else AccentSkyBlueStrong,
                modifier = Modifier.size(20.dp)
            )
        } else {
            StyledIcon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDark) AccentSkyBlue else AccentSkyBlueStrong,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun EngineTexts(title: String, subtitle: String, primaryText: Color, secondaryText: Color, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(text = title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
        Spacer(Modifier.height(2.dp))
        Text(text = subtitle, fontSize = 12.sp, color = secondaryText, lineHeight = 16.sp)
    }
}

@Composable
private fun EngineSwitchRow(
    position: SegmentPosition,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    isDark: Boolean,
    transparency: Float,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    enabled: Boolean = true,
    iconRes: Int? = null,
    onChange: (Boolean) -> Unit
) {
    GlassSegment(
        position = position,
        isDark = isDark,
        transparency = transparency,
        onClick = { onChange(!checked) },
        enabled = enabled,
        offFill = cardBg,
        offBorderColor = borderColor
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EngineIcon(icon, isDark, iconRes)
            Spacer(Modifier.width(14.dp))
            EngineTexts(title, subtitle, primaryText, secondaryText, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            ViauraSwitch(checked = checked, onCheckedChange = if (enabled) onChange else null, enabled = enabled)
        }
    }
}

@Composable
private fun EngineActionRow(
    position: SegmentPosition,
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    isDark: Boolean,
    transparency: Float,
    cardBg: Color,
    borderColor: Color,
    primaryText: Color,
    secondaryText: Color,
    iconRes: Int? = null,
    onClick: () -> Unit
) {
    GlassSegment(
        position = position,
        isDark = isDark,
        transparency = transparency,
        onClick = onClick,
        offFill = cardBg,
        offBorderColor = borderColor
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EngineIcon(icon, isDark, iconRes)
            Spacer(Modifier.width(14.dp))
            EngineTexts(title, subtitle, primaryText, secondaryText, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AccentSkyBlue.copy(alpha = 0.15f),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentSkyBlue.copy(alpha = 0.35f)),
                onClick = onClick
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentSkyBlue,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}
