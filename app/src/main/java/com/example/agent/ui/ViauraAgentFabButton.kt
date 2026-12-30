package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentPink
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightGlassSurface
import com.example.ui.theme.Neutral

/**
 * Floating Liquid Glass button styled identically to the Home Recent Play FAB,
 * displaying viaura_ai_icon.xml above the Recent Play button.
 * Entry point: HomeFloatingActionButtonsAndMiniPlayers. Documented in: brain/categories/settings.md.
 */
@Composable
internal fun ViauraAgentFabButton(
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val fabShape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .size(60.dp)
            .liquidGlassOr(fabShape, isDark, elevation = 8.dp, backdropBlur = true) {
                this
                    .shadow(
                        elevation = 18.dp,
                        shape = fabShape,
                        ambientColor = AccentSkyBlue.copy(alpha = 0.50f),
                        spotColor = AccentPink.copy(alpha = 0.60f)
                    )
                    .clip(fabShape)
                    .background(
                        if (isDark) {
                            Brush.linearGradient(
                                listOf(
                                    Neutral.D1E293B.copy(alpha = 0.95f),
                                    Neutral.D0F172A.copy(alpha = 0.95f)
                                )
                            )
                        } else {
                            Brush.linearGradient(listOf(LightGlassSurface, LightGlassSurface))
                        }
                    )
                    .then(
                        if (isDark) Modifier.border(1.5.dp, AccentGradient, fabShape)
                        else Modifier.border(1.5.dp, LightGlassBorder, fabShape)
                    )
            }
            .bounceClick(scaleDown = 0.88f, onClick = onClick)
            .testTag("viaura_ai_fab"),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.viaura_ai_icon),
            contentDescription = "Viaura AI",
            modifier = Modifier.size(36.dp)
        )
    }
}
