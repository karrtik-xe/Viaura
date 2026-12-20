package com.example.ui.components

import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.util.media.PluginBrowserState
import kotlinx.coroutines.delay

/**
 * Full-app in-app browser modal for media providers (`openWebView` / Cloudflare / verification / login).
 * Features browser navigation (Back / Forward / Reload / Stop), live HTTPS URL bar, stealth Ad-Block shield
 * with blocked counter, and system Back navigation through WebView history before closing.
 * Feature: Media Provider Browser. Entry point: [PluginBrowserHost]. Documented in: brain/categories/providers-and-cloudstream.md.
 */
@Composable
fun PluginBrowserHost() {
    val req by PluginBrowserState.current.collectAsState()
    val r = req ?: return

    val currentUrl by r.currentUrl.collectAsState()
    val pageTitle by r.pageTitle.collectAsState()
    val canGoBack by r.canGoBack.collectAsState()
    val canGoForward by r.canGoForward.collectAsState()
    val isLoading by r.isLoading.collectAsState()
    val loadProgress by r.loadProgress.collectAsState()
    val adBlockEnabled by r.adBlockEnabled.collectAsState()
    val blockedCount by r.blockedCount.collectAsState()

    val handleBack = {
        val wentBack = try {
            if (r.webView.canGoBack()) {
                r.webView.goBack()
                r.syncFromWebView()
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
        if (!wentBack) r.onCancel()
    }

    LaunchedEffect(r.id) {
        while (true) {
            r.syncFromWebView()
            delay(350L)
        }
    }

    val parsedDisplay = remember(currentUrl, pageTitle) {
        val uri = try { if (currentUrl.isNotBlank()) Uri.parse(currentUrl) else null } catch (_: Throwable) { null }
        val isHttps = uri?.scheme.equals("https", ignoreCase = true)
        val host = uri?.host.orEmpty()
        val path = uri?.encodedPath?.takeIf { it.isNotBlank() && it != "/" }.orEmpty()
        val label = when {
            host.isNotBlank() -> "$host$path"
            pageTitle.isNotBlank() -> pageTitle
            else -> "Browser"
        }
        isHttps to label
    }

    BackHandler { handleBack() }
    Dialog(
        onDismissRequest = { handleBack() },
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 10.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.90f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF14161A))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
            ) {
                // Header: Title + Description + Close button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = r.title.ifBlank { "Verify you are human" },
                            color = Color.White,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = r.description.ifBlank { "Complete the check below, then tap Done." },
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                            .clickable { r.onCancel() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.viaura_close_circle),
                            contentDescription = "Close",
                            tint = Color(0xFFD1D5DB),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Browser Navigation Bar: Back, Forward, HTTPS Address Pill, Reload/Stop, Ad-Block Shield
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowserNavIconButton(
                        iconRes = R.drawable.viaura_arrow_back,
                        contentDescription = "Back",
                        enabled = canGoBack,
                        onClick = {
                            try {
                                if (r.webView.canGoBack()) {
                                    r.webView.goBack()
                                    r.syncFromWebView()
                                }
                            } catch (_: Throwable) {}
                        }
                    )
                    BrowserNavIconButton(
                        iconRes = R.drawable.viaura_arrow_right_solid,
                        contentDescription = "Forward",
                        enabled = canGoForward,
                        onClick = {
                            try {
                                if (r.webView.canGoForward()) {
                                    r.webView.goForward()
                                    r.syncFromWebView()
                                }
                            } catch (_: Throwable) {}
                        }
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(
                                if (parsedDisplay.first) R.drawable.viaura_lock else R.drawable.viaura_lock_unlocked
                            ),
                            contentDescription = null,
                            tint = if (parsedDisplay.first) Color(0xFF34D399) else Color(0xFFFBBF24),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = parsedDisplay.second,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BrowserNavIconButton(
                        iconRes = if (isLoading) R.drawable.viaura_close_circle else R.drawable.viaura_refresh,
                        contentDescription = if (isLoading) "Stop" else "Reload",
                        enabled = true,
                        onClick = {
                            try {
                                if (isLoading) r.webView.stopLoading() else r.webView.reload()
                            } catch (_: Throwable) {}
                        }
                    )
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (adBlockEnabled) Color(0xFF10B981).copy(alpha = 0.16f)
                                else Color.White.copy(alpha = 0.07f)
                            )
                            .border(
                                1.dp,
                                if (adBlockEnabled) Color(0xFF34D399).copy(alpha = 0.45f)
                                else Color.White.copy(alpha = 0.12f),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                r.adBlockEnabled.value = !adBlockEnabled
                                try { r.webView.reload() } catch (_: Throwable) {}
                            }
                            .padding(horizontal = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(
                                if (adBlockEnabled) R.drawable.viaura_shield_check else R.drawable.viaura_shield_minimalistic
                            ),
                            contentDescription = "Ad Block",
                            tint = if (adBlockEnabled) Color(0xFF34D399) else Color(0xFF9CA3AF),
                            modifier = Modifier.size(16.dp)
                        )
                        if (adBlockEnabled && blockedCount > 0) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = blockedCount.toString(),
                                color = Color(0xFF6EE7B7),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Thin loading progress bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(Color.White.copy(alpha = 0.06f))
                ) {
                    if (isLoading && loadProgress in 1..99) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((loadProgress / 100f).coerceIn(0.05f, 1f))
                                .background(AccentGradient)
                        )
                    }
                }

                // WebView body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = {
                            val wv: WebView = r.webView
                            (wv.parent as? ViewGroup)?.removeView(wv)
                            wv.layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            wv
                        },
                        onRelease = { v -> (v.parent as? ViewGroup)?.removeView(v) }
                    )
                }

                // Footer: Reload + Done
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF191C22))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.09f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                            .clickable { try { r.webView.reload() } catch (_: Throwable) {} }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.viaura_refresh),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text("Reload", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(AccentGradient)
                            .clickable { r.onDone() }
                            .padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.viaura_check_circle),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Done", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserNavIconButton(
    iconRes: Int,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = if (enabled) 0.10f else 0.04f))
            .border(1.dp, Color.White.copy(alpha = if (enabled) 0.14f else 0.06f), RoundedCornerShape(12.dp))
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = if (enabled) AccentSkyBlue else Color.White,
            modifier = Modifier.size(16.dp)
        )
    }
}
