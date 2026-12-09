package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkGlassSurface
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.LocalAppFontFamily
import kotlinx.coroutines.launch

/**
 * Adds a smooth Material 3 spring overshoot & settle bounce when a bottom sheet opens.
 */
fun Modifier.viauraSheetSpringBounce(): Modifier = composed {
    val offsetY = remember { Animatable(54f) }
    val scale = remember { Animatable(0.975f) }
    LaunchedEffect(Unit) {
        launch {
            offsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = 340f
                )
            )
        }
        launch {
            scale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 360f
                )
            )
        }
    }
    this.graphicsLayer {
        translationY = offsetY.value
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Shared Liquid Glass bottom sheet container matching Viaura's Playlist Options sheet styling,
 * complete with translucent frosted surface, top specular sheen, window blur-behind, and
 * Material 3 spring bounce entrance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViauraGlassBottomSheet(
    isDark: Boolean,
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    showDragHandle: Boolean = true,
    bottomPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val panelTransparency = LocalPanelTransparency.current
    val sheetBg = glassPanelColor(isDark, panelTransparency)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = primaryText,
        scrimColor = Color.Black.copy(alpha = if (LocalLiquidGlass.current) 0.24f else 0.35f),
        shape = sheetShape,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        EdgeToEdgeSheetWindowEffect()
        LiquidDialogBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(liquidGlassSheenBrush(isDark))
                .liquidGlassEdge(sheetShape, isDark)
                .viauraSheetSpringBounce()
                .navigationBarsPadding()
                .padding(bottom = bottomPadding)
        ) {
            if (showDragHandle) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(
                                if (isDark) Color.White.copy(alpha = 0.22f)
                                else Color.Black.copy(alpha = 0.22f)
                            )
                    )
                }
            }
            content()
        }
    }
}

/**
 * Viaura's signature bottom-sheet title header with the vertical gradient accent bar.
 */
@Composable
fun ViauraSheetHeader(
    title: String,
    isDark: Boolean,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    leadingBadge: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val font = LocalAppFontFamily.current

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(if (subtitle.isNullOrBlank()) 20.dp else 32.dp)
                    .clip(RoundedCornerShape(50))
                    .background(AccentGradient)
            )
            if (leadingBadge != null) {
                leadingBadge()
            }
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = font,
                    color = primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        fontFamily = font,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

/**
 * Unified Viaura text input box with animated Material 3 floating label that smoothly rises
 * to the outline border when focused or populated, respecting Viaura's active font & Liquid Glass style.
 */
@Composable
fun ViauraOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    cornerRadius: Dp = 22.dp
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val accent = if (isDark) AccentSkyBlueStrong else AccentSkyBlue
    val font = LocalAppFontFamily.current

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            Text(
                text = label,
                fontFamily = font,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        placeholder = if (!placeholder.isNullOrBlank()) {
            {
                Text(
                    text = placeholder,
                    fontFamily = font,
                    color = secondaryText.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else null,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        singleLine = singleLine,
        enabled = enabled,
        minLines = minLines,
        maxLines = maxLines,
        isError = isError,
        supportingText = supportingText,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        textStyle = TextStyle(
            fontFamily = font,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = primaryText
        ),
        shape = RoundedCornerShape(cornerRadius),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = primaryText,
            unfocusedTextColor = primaryText,
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            focusedBorderColor = accent,
            unfocusedBorderColor = borderColor,
            focusedLabelColor = accent,
            unfocusedLabelColor = secondaryText,
            focusedLeadingIconColor = accent,
            unfocusedLeadingIconColor = secondaryText,
            focusedTrailingIconColor = accent,
            unfocusedTrailingIconColor = secondaryText,
            cursorColor = accent
        ),
        modifier = modifier
    )
}

/**
 * Original full-brand-colored Media Server logo (Jellyfin purple-cyan, Plex gold/dark, Emby green)
 * with Viaura's animated shining sweep effect.
 */
@Composable
fun ViauraServerBrandIcon(
    serverTypeId: String,
    modifier: Modifier = Modifier,
    iconSize: Dp = 34.dp
) {
    val (drawableRes, brandGradient, badgeBg) = when (serverTypeId.lowercase()) {
        "plex" -> Triple(
            R.drawable.ic_server_plex,
            listOf(Color(0xFFFFB72B), Color(0xFFE5A00D), Color(0xFFCC7B19), Color(0xFFFFB72B)),
            Color(0xFF282A2D)
        )
        "emby" -> Triple(
            R.drawable.ic_server_emby,
            listOf(Color(0xFF66D15E), Color(0xFF52B54B), Color(0xFF2E8B57), Color(0xFF66D15E)),
            null
        )
        else -> Triple(
            R.drawable.ic_server_jellyfin,
            listOf(Color(0xFFAA5CC3), Color(0xFF6B7CE5), Color(0xFF00A4DC), Color(0xFFAA5CC3)),
            null
        )
    }

    val transition = rememberInfiniteTransition(label = "serverBrandShine")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "serverBrandGradientPhase"
    )
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "serverBrandSweep"
    )

    Box(
        modifier = modifier.size(iconSize),
        contentAlignment = Alignment.Center
    ) {
        if (badgeBg != null) {
            Box(
                modifier = Modifier
                    .size(iconSize * 0.86f)
                    .clip(CircleShape)
                    .background(badgeBg)
            )
        }
        Icon(
            painter = painterResource(drawableRes),
            contentDescription = serverTypeId,
            tint = Color.Black,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val w = size.width
                    val h = size.height
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = brandGradient,
                            start = Offset(-w * phase, 0f),
                            end = Offset(w * (2f - phase), h)
                        ),
                        blendMode = BlendMode.SrcIn
                    )
                    val bandX = -w + sweep * w * 3f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent),
                            start = Offset(bandX, 0f),
                            end = Offset(bandX + w * 0.9f, h)
                        ),
                        blendMode = BlendMode.SrcAtop
                    )
                }
        )
    }
}
