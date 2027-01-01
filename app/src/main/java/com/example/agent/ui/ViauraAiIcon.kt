package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.example.R
import com.example.ui.theme.AccentGradientColors

/**
 * Viaura AI icon: chat ring and sparkles (viaura_ai_icon.xml) tinted with the App Theme gradient,
 * with the same play glyph as the Recent Play button in the centre.
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun ViauraAiIcon(size: Dp, modifier: Modifier = Modifier) {
    val colors = AccentGradientColors
    Box(
        modifier = modifier.size(size).semantics { contentDescription = "Viaura AI" },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.viaura_ai_icon),
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.linearGradient(
                            colors,
                            start = Offset(this.size.width * 0.15f, this.size.height * 0.15f),
                            end = Offset(this.size.width * 0.85f, this.size.height * 0.85f)
                        ),
                        blendMode = BlendMode.SrcIn
                    )
                }
        )
        PlayGradientLogoIcon(size = size * 0.5f)
    }
}
