package com.example.util.media

import android.webkit.WebView
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * The in-app browser of `providerContext.openWebView` (like Vega's WafWebViewDialog): when a site needs a tap / captcha
 * ("Verify you are human") or a login, the SAME WebView that [PluginWebViewSolver] works with is shown in a dialog
 * ([com.example.ui.components.PluginBrowserHost]) so the user can finish the check inside the app, then tap Done.
 */
object PluginBrowserState {
    class Request(
        val id: Long,
        val title: String,
        val description: String,
        val webView: WebView,
        val onDone: () -> Unit,
        val onCancel: () -> Unit,
        initialUrl: String = ""
    ) {
        val currentUrl = MutableStateFlow(initialUrl)
        val pageTitle = MutableStateFlow("")
        val canGoBack = MutableStateFlow(false)
        val canGoForward = MutableStateFlow(false)
        val isLoading = MutableStateFlow(false)
        val loadProgress = MutableStateFlow(0)
        val adBlockEnabled = MutableStateFlow(true)
        val blockedCount = MutableStateFlow(0)

        fun syncFromWebView() {
            try {
                webView.url?.takeIf { it.isNotBlank() }?.let { currentUrl.value = it }
                webView.title?.takeIf { it.isNotBlank() }?.let { pageTitle.value = it }
                canGoBack.value = webView.canGoBack()
                canGoForward.value = webView.canGoForward()
            } catch (_: Throwable) {}
        }
    }

    val current = MutableStateFlow<Request?>(null)
    private val ids = AtomicLong(1L)

    fun showRequest(request: Request): Long {
        request.syncFromWebView()
        current.value = request
        return request.id
    }

    fun newRequestId(): Long = ids.getAndIncrement()

    fun show(
        webView: WebView,
        title: String,
        description: String,
        onDone: () -> Unit,
        onCancel: () -> Unit,
        initialUrl: String = ""
    ): Long {
        val id = ids.getAndIncrement()
        val req = Request(id, title, description, webView, onDone, onCancel, initialUrl)
        req.syncFromWebView()
        current.value = req
        return id
    }

    fun hide(id: Long) {
        val c = current.value
        if (c != null && c.id == id) current.value = null
    }
}
