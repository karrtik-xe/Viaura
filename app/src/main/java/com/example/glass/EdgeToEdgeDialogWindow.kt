package com.example.ui.components

import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentMid
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/**
 * Ensures any Compose Dialog window expands strictly edge-to-edge across 100% of the display,
 * including behind the status bar, camera notch / punch-hole cutout, and navigation bar,
 * with fully transparent system window backgrounds.
 */
fun configureEdgeToEdgeDialogWindow(
    view: android.view.View,
    isLightStatusBars: Boolean = false,
    isLightNavBars: Boolean = false
) {
    fun applyConfig() {
        var window: android.view.Window? = (view as? DialogWindowProvider)?.window
        if (window == null) {
            var current: android.view.ViewParent? = view.parent
            while (current != null) {
                if (current is DialogWindowProvider) {
                    window = current.window
                    break
                }
                current = current.parent
            }
        }

        window?.let { win ->
            WindowCompat.setDecorFitsSystemWindows(win, false)
            win.setWindowAnimations(0)
            win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            win.clearFlags(
                WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
            )
            win.addFlags(
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            )
            // Legacy layout flags required under targetSdk = 28 so OEM skins (e.g. HyperOS/MIUI)
            // extend floating Dialog windows behind the status bar, camera cutout, and nav bar.
            @Suppress("DEPRECATION")
            win.decorView.systemUiVisibility =
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                win.attributes = win.attributes.apply {
                    layoutInDisplayCutoutMode =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        } else {
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        fitInsetsTypes = 0
                        fitInsetsSides = 0
                    }
                }
            }
            win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            win.decorView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            win.decorView.setPadding(0, 0, 0, 0)
            win.decorView.fitsSystemWindows = false
            win.statusBarColor = android.graphics.Color.TRANSPARENT
            win.navigationBarColor = android.graphics.Color.TRANSPARENT
            win.setDimAmount(0.0f)
            // Always anchor the dialog window and its DialogLayout hierarchy to the bottom edge
            // AFTER layout/cutout/systemUiVisibility flags are active, so sheets ALWAYS emerge
            // flush from the real bottom of the screen even if an OEM caps Dialog height.
            pinDialogWindowToDisplay(win, view)
            pinDialogHierarchyToBottom(win, view)
            // Liquid Glass: blur the app behind every dialog / sheet window (Android 12+, no-op when OFF)
            applyLiquidWindowBlur(win)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Prevent the system from drawing its own light/dark contrast
                // scrim behind the status/nav bars, which otherwise shows up as
                // a stray solid strip on top of our own transparent scrim,
                // breaking the seamless edge-to-edge look of the dialog.
                win.isStatusBarContrastEnforced = false
                win.isNavigationBarContrastEnforced = false
            }

            val insetsController = WindowCompat.getInsetsController(win, win.decorView)
            insetsController.isAppearanceLightStatusBars = isLightStatusBars
            insetsController.isAppearanceLightNavigationBars = isLightNavBars
        }
    }

    applyConfig()
    view.post { applyConfig() }
    // Closed-loop check: whatever the phone's window manager does with the requested size, the window is measured and
    // corrected until it really covers the whole display (top edge at 0, bottom edge at the real screen bottom).
    view.post { installDialogFrameSync(view) }
}

/**
 * Call at the top of a ModalBottomSheet's content: gives that sheet window the same edge-to-edge / full display size setup as
 * every other sheet, so on phones with black bars or 3-button navigation the sheet reaches the real screen edge.
 */
@androidx.compose.runtime.Composable
fun EdgeToEdgeSheetWindowEffect() {
    val view = LocalView.current
    val dark = com.example.ui.theme.isAppInDarkTheme()
    DisposableEffect(view, dark) {
        configureEdgeToEdgeDialogWindow(view = view, isLightStatusBars = !dark, isLightNavBars = !dark)
        onDispose { }
    }
}

private fun findActivity(context: android.content.Context): android.app.Activity? {
    var c: android.content.Context? = context
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

private fun pinDialogWindowToDisplay(win: android.view.Window, view: android.view.View) {
    try {
        val activity = findActivity(view.context)
        if (activity != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && (activity.isInMultiWindowMode || activity.isInPictureInPictureMode)) return
        }
        val wm = view.context.getSystemService(android.content.Context.WINDOW_SERVICE) as? WindowManager ?: return
        val width: Int
        val height: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            width = b.width()
            height = b.height()
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            width = dm.widthPixels
            height = dm.heightPixels
        }
        if (width <= 0 || height <= 0) return
        win.setGravity(android.view.Gravity.BOTTOM or android.view.Gravity.FILL_HORIZONTAL)
        val lp = win.attributes
        if (lp.gravity != (android.view.Gravity.BOTTOM or android.view.Gravity.FILL_HORIZONTAL) ||
            lp.x != 0 || lp.y != 0 || lp.width != width || lp.height != height
        ) {
            lp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.FILL_HORIZONTAL
            lp.x = 0
            lp.y = 0
            lp.width = width
            lp.height = height
            win.attributes = lp
        }
    } catch (_: Throwable) {
    }
}

/**
 * Walks up from Compose's AndroidComposeView through DialogLayout to decorView so no ancestor
 * keeps OEM fitsSystemWindows padding, and pins every FrameLayout child (including DialogLayout
 * inside android.R.id.content) to the bottom edge so sheets never float above the navigation bar.
 */
private fun pinDialogHierarchyToBottom(win: android.view.Window, view: android.view.View) {
    try {
        val decor = win.decorView
        val targetGravity = android.view.Gravity.BOTTOM or android.view.Gravity.FILL_HORIZONTAL
        var current: android.view.View? = view
        while (current != null) {
            current.fitsSystemWindows = false
            if (current.paddingLeft != 0 || current.paddingTop != 0 ||
                current.paddingRight != 0 || current.paddingBottom != 0
            ) {
                current.setPadding(0, 0, 0, 0)
            }
            if (current !== decor) {
                (current.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { flp ->
                    if (flp.width != android.view.ViewGroup.LayoutParams.MATCH_PARENT ||
                        flp.height != android.view.ViewGroup.LayoutParams.MATCH_PARENT ||
                        flp.gravity != targetGravity
                    ) {
                        flp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        flp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        flp.gravity = targetGravity
                        current.layoutParams = flp
                    }
                }
            }
            if (current === decor) break
            current = current.parent as? android.view.View
        }
    } catch (_: Throwable) {
    }
}

/**
 * Returns the top inset in pixels needed to sit just below the camera cutout / status bar
 * without double-padding or jumping on open (reads synchronously from the Activity window
 * and subtracts the dialog window's own Y offset on screen).
 */
internal fun resolveDialogStatusTopPx(view: android.view.View): Int {
    return try {
        val actDecor = findActivity(view.context)?.window?.decorView
        val actInsets = actDecor?.let { androidx.core.view.ViewCompat.getRootWindowInsets(it) }
        val rootInsets = androidx.core.view.ViewCompat.getRootWindowInsets(view)
        val cutoutTop = maxOf(
            actInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout())?.top ?: 0,
            rootInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout())?.top ?: 0
        )
        val statusTop = maxOf(
            actInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0,
            rootInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0
        )
        val targetTop = if (cutoutTop > 0) cutoutTop else statusTop
        val win = findDialogWindow(view)
        val decorLoc = IntArray(2)
        val alreadyOffsetY = if (win != null && win.decorView.isAttachedToWindow) {
            win.decorView.getLocationOnScreen(decorLoc)
            decorLoc[1].coerceAtLeast(0)
        } else 0
        (targetTop - alreadyOffsetY).coerceAtLeast(0)
    } catch (_: Throwable) {
        0
    }
}

/**
 * Returns the bottom inset in pixels reliably even inside a Dialog where fitInsetsTypes = 0 zeroes
 * Jetpack Compose's WindowInsets.navigationBars on some phones.
 */
internal fun resolveDialogBottomInsetPx(view: android.view.View): Int {
    return try {
        val rootInsets = androidx.core.view.ViewCompat.getRootWindowInsets(view)
        val sys = rootInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        val actDecor = findActivity(view.context)?.window?.decorView
        val actInsets = actDecor?.let { androidx.core.view.ViewCompat.getRootWindowInsets(it) }
            ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        maxOf(sys, actInsets)
    } catch (_: Throwable) {
        0
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Real-frame correction. Some phones (OEM skins, 3-button / gesture navigation, "full screen display" compat modes) place a
// dialog / sheet window a navigation-bar height too short or too high, even with MATCH_PARENT + LAYOUT_NO_LIMITS + exact pixel
// size. The sheet is then cut at the bottom and the plain app shows under it. Instead of trusting the request, the window is
// MEASURED (getLocationOnScreen + size) and the layout params are corrected until the measured frame equals the display.
// ---------------------------------------------------------------------------------------------------------------------

private val frameSyncedWindows = java.util.WeakHashMap<android.view.Window, Boolean>()

private fun findDialogWindow(view: android.view.View): android.view.Window? {
    (view as? DialogWindowProvider)?.window?.let { return it }
    var current: android.view.ViewParent? = view.parent
    while (current != null) {
        if (current is DialogWindowProvider) return current.window
        current = current.parent
    }
    return null
}

/** Real display size in px, or null in split-screen / freeform / PiP (where the window is legitimately smaller). */
private fun realDisplaySizeOrNull(view: android.view.View): IntArray? {
    return try {
        val activity = findActivity(view.context)
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            (activity.isInMultiWindowMode || activity.isInPictureInPictureMode)
        ) return null
        val wm = view.context.getSystemService(android.content.Context.WINDOW_SERVICE) as? WindowManager ?: return null
        val width: Int
        val height: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            width = b.width()
            height = b.height()
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            width = dm.widthPixels
            height = dm.heightPixels
        }
        if (width <= 0 || height <= 0) null else intArrayOf(width, height)
    } catch (_: Throwable) {
        null
    }
}

private fun installDialogFrameSync(view: android.view.View) {
    try {
        val win = findDialogWindow(view) ?: return
        if (frameSyncedWindows.put(win, true) != null) return
        val decor = win.decorView
        var fixes = 0
        var lastKey = 0L
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            try {
                val display = realDisplaySizeOrNull(decor) ?: return@OnGlobalLayoutListener
                if (decor.width <= 0 || decor.height <= 0) return@OnGlobalLayoutListener
                // new target (rotation / fold / window resize): the correction budget starts again
                val key = display[0].toLong() * 100000L + display[1].toLong()
                if (key != lastKey) {
                    lastKey = key
                    fixes = 0
                }
                val loc = IntArray(2)
                decor.getLocationOnScreen(loc)
                val bottom = loc[1] + decor.height
                val bottomGap = display[1] - bottom
                val dw = display[0] - decor.width
                val dh = display[1] - decor.height
                // Pin root DialogLayout (and any FrameLayout container up to decorView) to bottom so
                // Compose screenHeightDp capping never leaves sheets floating above the screen bottom.
                pinDialogHierarchyToBottom(win, view)
                if (kotlin.math.abs(bottomGap) <= 1 && kotlin.math.abs(dw) <= 1 && kotlin.math.abs(dh) <= 1) {
                    return@OnGlobalLayoutListener
                }
                if (fixes >= 4) return@OnGlobalLayoutListener
                fixes++
                val lp = win.attributes
                lp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.FILL_HORIZONTAL
                lp.x = 0
                lp.y = 0
                // Never expand beyond real display height or shift lp.y negatively upward (that lifted the bottom edge!).
                lp.width = display[0]
                lp.height = display[1]
                win.attributes = lp
            } catch (_: Throwable) {
            }
        }
        decor.viewTreeObserver.addOnGlobalLayoutListener(listener)
        decor.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) {}
            override fun onViewDetachedFromWindow(v: android.view.View) {
                try {
                    if (v.viewTreeObserver.isAlive) v.viewTreeObserver.removeOnGlobalLayoutListener(listener)
                } catch (_: Throwable) {
                }
                frameSyncedWindows.remove(win)
                v.removeOnAttachStateChangeListener(this)
            }
        })
        decor.requestLayout()
    } catch (_: Throwable) {
    }
}
