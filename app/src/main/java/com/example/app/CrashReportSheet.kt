package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val VIAURA_GITHUB_ISSUES_URL = "https://github.com/karrtik-xe/Viaura/issues/new"
private const val VIAURA_TELEGRAM_URL = "https://t.me/god_kartik_viaura"

private fun createCrashReportTxtFile(context: Context, cleanReport: String): File? {
    return try {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Viaura_Crash_$stamp.txt"
        val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
        // Clean up older temporary crash text exports so cache stays tiny
        sharedDir.listFiles()?.filter { it.name.startsWith("Viaura_Crash_") && it.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(3)
            ?.forEach { it.delete() }
        File(sharedDir, fileName).apply { writeText(cleanReport) }
    } catch (_: Throwable) {
        null
    }
}

private fun saveCrashReportToDownloads(context: Context, cleanReport: String): File? {
    return try {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Viaura_Crash_$stamp.txt"
        @Suppress("DEPRECATION")
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val targetDir = if (publicDownloads != null && (publicDownloads.exists() || publicDownloads.mkdirs()) && publicDownloads.canWrite()) {
            publicDownloads
        } else {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(context.cacheDir, "shared").apply { mkdirs() }
        }
        File(targetDir, fileName).apply { writeText(cleanReport) }
    } catch (_: Throwable) {
        null
    }
}

private fun copyCrashReport(context: Context, cleanReport: String) {
    try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Viaura Crash Report", cleanReport))
    } catch (_: Throwable) {
    }
}

private fun shareCrashTxtToTelegram(context: Context, cleanReport: String) {
    copyCrashReport(context, cleanReport)
    val file = createCrashReportTxtFile(context, cleanReport)
    val uri = file?.let {
        try {
            FileProvider.getUriForFile(context, "${context.packageName}.provider", it)
        } catch (_: Throwable) {
            null
        }
    }
    if (uri != null) {
        val telegramPackages = listOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram",
            "tw.nekomimi.nekogram",
            "uz.unnarsx.cherrygram"
        )
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Viaura Crash Report")
            putExtra(Intent.EXTRA_TEXT, "Viaura Crash Report ($VIAURA_TELEGRAM_URL)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(context.contentResolver, "Crash Report", uri)
        }
        val installedTelegram = telegramPackages.firstOrNull { pkg ->
            try {
                context.packageManager.getLaunchIntentForPackage(pkg) != null
            } catch (_: Throwable) {
                false
            }
        }
        try {
            if (installedTelegram != null) {
                context.startActivity(Intent(baseIntent).setPackage(installedTelegram))
                return
            }
        } catch (_: Throwable) {
        }
        try {
            context.startActivity(Intent.createChooser(baseIntent, "Share crash .txt via Telegram"))
            return
        } catch (_: Throwable) {
        }
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(VIAURA_TELEGRAM_URL)))
    } catch (_: Throwable) {
        Toast.makeText(context, "Crash report copied to clipboard", Toast.LENGTH_SHORT).show()
    }
}

private fun shareCrashTxtToGitHub(context: Context, cleanReport: String) {
    copyCrashReport(context, cleanReport)
    val savedFile = saveCrashReportToDownloads(context, cleanReport) ?: createCrashReportTxtFile(context, cleanReport)
    val shortBody = cleanReport.take(1500)
    val issueUri = Uri.parse(VIAURA_GITHUB_ISSUES_URL).buildUpon()
        .appendQueryParameter("title", "[Crash Report] App crashed on last run")
        .appendQueryParameter(
            "body",
            "### Crash Report\n*(Full `.txt` report copied to clipboard & saved${if (savedFile != null) " as `${savedFile.name}` in Downloads" else ""})*\n\n```\n$shortBody\n```"
        )
        .build()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, issueUri))
        val msg = if (savedFile != null) {
            "Saved ${savedFile.name} & copied report — attach or paste on GitHub"
        } else {
            "Crash report copied — paste in GitHub issue"
        }
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    } catch (_: Throwable) {
        val shareFile = createCrashReportTxtFile(context, cleanReport)
        val uri = shareFile?.let {
            try { FileProvider.getUriForFile(context, "${context.packageName}.provider", it) } catch (_: Throwable) { null }
        }
        if (uri != null) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Viaura Crash Report")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                context.startActivity(Intent.createChooser(intent, "Share crash .txt"))
            } catch (_: Throwable) {
                Toast.makeText(context, "Crash report copied to clipboard", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/**
 * Shows the reason of the previous run's crash (see CrashReporter). Same bottom sheet as the Download sheet (it follows the
 * glass / normal look of the app) with Close, Copy, GitHub, and Telegram actions at the bottom.
 */
@Composable
fun CrashReportDialog(
    report: String,
    isDark: Boolean,
    glassBlurTransparency: Float,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    // characters a font cannot draw (replacement characters / control codes) used to show as "?" boxes
    val cleanReport = remember(report) { com.example.util.CrashTombstoneDecoder.sanitize(report) }
    val primary = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondary = if (isDark) DarkTextSecondary else LightTextSecondary
    val pillBg = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f)
    DownloadGlassSheet(isDark = isDark, glassBlurTransparency = glassBlurTransparency, onDismiss = onDismiss) {
        Text(
            text = "The app crashed last time",
            color = primary, fontSize = 22.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
        )
        // Detailed monospace code box so the full crash stacktrace & cause can be read and copied easily
        val reportMax = minOf(320.dp, (LocalConfiguration.current.screenHeightDp * 0.36f).dp)
        val codeBg = if (isDark) Color(0xFF0A0F1A) else Color(0xFFF1F5F9)
        val codeBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = reportMax)
                .clip(RoundedCornerShape(14.dp))
                .background(codeBg)
                .border(1.dp, codeBorder, RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            SelectionContainer {
                Text(
                    text = cleanReport,
                    color = primary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.5.sp
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .border(1.dp, pillBorder, RoundedCornerShape(50))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        shareCrashTxtToGitHub(context, cleanReport)
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BugReport,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("GitHub (.txt)", color = primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .border(1.dp, pillBorder, RoundedCornerShape(50))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        shareCrashTxtToTelegram(context, cleanReport)
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Telegram (.txt)", color = primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Close", color = primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(AccentGradient)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        copyCrashReport(context, cleanReport)
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Copy", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
