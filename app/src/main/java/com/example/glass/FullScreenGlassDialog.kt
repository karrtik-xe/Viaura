package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import com.example.R

/** Window of the surrounding [FullScreenGlassDialog] (needed to hide the system bars of that window). */
val LocalGlassDialogWindow = staticCompositionLocalOf<Window?> { null }

/**
 * Full-screen non-floating translucent glass sheet dialog.
 *
 * Unlike Compose's `Dialog(...)` (which uses a floating `DialogWindowTheme` and a `DialogLayout`
 * whose `onMeasure` caps height to `configuration.screenHeightDp`), this uses a non-floating
 * `ComponentDialog` (`windowIsFloating = false`) with a plain `ComposeView`. On OEM skins such
 * as HyperOS/MIUI under `targetSdk = 28`, the window covers strictly 100% of the physical display
 * from behind the status bar / camera cutout (y = 0) down to the true bottom edge — eliminating
 * both top shadow gaps and floating bottom gaps permanently.
 */
@Composable
fun FullScreenGlassDialog(
    onDismissRequest: () -> Unit,
    isLightStatusBars: Boolean = false,
    isLightNavBars: Boolean = false,
    enableWindowBlur: Boolean = true,
    content: @Composable () -> Unit
) {
    val hostView = LocalView.current
    val composition = rememberCompositionContext()
    val currentOnDismiss = rememberUpdatedState(onDismissRequest)
    val currentContent = rememberUpdatedState(content)
    val currentLightStatus = rememberUpdatedState(isLightStatusBars)
    val currentLightNav = rememberUpdatedState(isLightNavBars)
    val currentEnableBlur = rememberUpdatedState(enableWindowBlur)

    val dialog = remember(hostView) {
        val hostContext = findHostActivity(hostView.context) ?: hostView.context
        ComponentDialog(hostContext, R.style.Theme_Viaura_FullScreenSheet).apply {
            val dialogRef = this
            setCancelable(false)
            setCanceledOnTouchOutside(false)
            onBackPressedDispatcher.addCallback(
                this,
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        currentOnDismiss.value()
                    }
                }
            )
            window?.let { win ->
                configureFullScreenSheetWindow(
                    window = win,
                    isLightStatusBars = currentLightStatus.value,
                    isLightNavBars = currentLightNav.value,
                    enableWindowBlur = currentEnableBlur.value
                )
            }
            val composeView = ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setParentCompositionContext(composition)
                setContent {
                    val win = dialogRef.window
                    if (win != null && currentEnableBlur.value) {
                        val liquid = LocalLiquidGlass.current
                        val blurStrength = LocalLiquidGlassParams.current.blur
                        val sliderValue = LocalPanelTransparency.current
                        DisposableEffect(win, liquid, blurStrength, sliderValue) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                try {
                                    val effectiveBlur = if (liquid) blurStrength else 100f
                                    val radius = liquidWindowBlurRadius(effectiveBlur, sliderValue)
                                    val attrs = win.attributes
                                    if (radius > 0) {
                                        if (attrs.blurBehindRadius != radius ||
                                            (attrs.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) == 0
                                        ) {
                                            win.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                                            attrs.blurBehindRadius = radius
                                            win.attributes = attrs
                                        }
                                    } else if ((attrs.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0 ||
                                        attrs.blurBehindRadius != 0
                                    ) {
                                        win.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                                        attrs.blurBehindRadius = 0
                                        win.attributes = attrs
                                    }
                                } catch (_: Throwable) {
                                }
                            }
                            onDispose { }
                        }
                    }
                    CompositionLocalProvider(
                        LocalOnBackPressedDispatcherOwner provides dialogRef,
                        LocalGlassDialogWindow provides dialogRef.window
                    ) {
                        currentContent.value()
                    }
                }
            }
            setContentView(
                composeView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            window?.decorView?.let { decor ->
                hostView.findViewTreeViewModelStoreOwner()?.let { vmOwner ->
                    decor.setViewTreeViewModelStoreOwner(vmOwner)
                }
            }
        }
    }

    SideEffect {
        dialog.window?.let { win ->
            val controller = WindowCompat.getInsetsController(win, win.decorView)
            controller.isAppearanceLightStatusBars = isLightStatusBars
            controller.isAppearanceLightNavigationBars = isLightNavBars
        }
    }

    DisposableEffect(dialog) {
        try {
            val activity = findHostActivity(hostView.context)
            if (activity == null || (!activity.isFinishing && !activity.isDestroyed)) {
                dialog.show()
                dialog.window?.let { win ->
                    configureFullScreenSheetWindow(
                        window = win,
                        isLightStatusBars = currentLightStatus.value,
                        isLightNavBars = currentLightNav.value,
                        enableWindowBlur = currentEnableBlur.value
                    )
                }
            }
        } catch (_: Throwable) {
        }
        onDispose {
            try {
                if (dialog.isShowing) dialog.dismiss()
            } catch (_: Throwable) {
            }
        }
    }
}

private fun configureFullScreenSheetWindow(
    window: Window,
    isLightStatusBars: Boolean,
    isLightNavBars: Boolean,
    enableWindowBlur: Boolean
) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.setWindowAnimations(0)
    window.setLayout(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT
    )
    window.setGravity(Gravity.FILL)
    window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    window.clearFlags(
        WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
    )
    window.addFlags(
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    )
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility =
        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    window.attributes = window.attributes.apply {
        width = WindowManager.LayoutParams.MATCH_PARENT
        height = WindowManager.LayoutParams.MATCH_PARENT
        gravity = Gravity.FILL
        x = 0
        y = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            fitInsetsSides = 0
        }
    }
    window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
    window.decorView.setBackgroundColor(AndroidColor.TRANSPARENT)
    window.decorView.setPadding(0, 0, 0, 0)
    window.decorView.fitsSystemWindows = false
    window.statusBarColor = AndroidColor.TRANSPARENT
    window.navigationBarColor = AndroidColor.TRANSPARENT
    window.setDimAmount(0f)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
    }
    window.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
    )
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.isAppearanceLightStatusBars = isLightStatusBars
    controller.isAppearanceLightNavigationBars = isLightNavBars
    if (enableWindowBlur) {
        applyLiquidWindowBlur(window)
    }
}

private fun findHostActivity(context: Context): Activity? {
    var c: Context? = context
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
