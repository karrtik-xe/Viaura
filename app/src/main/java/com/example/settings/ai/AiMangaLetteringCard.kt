package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiFeaturesSettings
import com.example.ai.MangaFontStyle
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentSkyBlue
import kotlin.math.roundToInt

/**
 * Font and text size of translated manga lettering.
 * Feature: Manga translation settings. Entry point: AiMangaTranslateSettingsSection.kt.
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun AiMangaLetteringCard(
    settings: AiFeaturesSettings,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    update: ((AiFeaturesSettings) -> AiFeaturesSettings) -> Unit
) {
    var size by remember(settings.mangaTextScale) { mutableFloatStateOf(settings.mangaTextScale) }
    Column(Modifier.fillMaxWidth()) {
        Text("Translated Text Font", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MangaFontStyle.entries.forEach { font ->
                val selected = font.id == settings.mangaFontId
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) AccentSkyBlue.copy(alpha = 0.22f) else Color.Transparent)
                        .border(1.dp, if (selected) AccentSkyBlue else borderColor, RoundedCornerShape(12.dp))
                        .clickable { update { it.copy(mangaFontId = font.id) } }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(font.label, fontSize = 11.5.sp, color = if (selected) AccentSkyBlue else primaryText)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Translated Text Size", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
        Text("${(size * 100).roundToInt()}%", fontSize = 11.5.sp, color = secondaryText)
        ViauraSlider(
            value = size,
            onValueChange = { size = it },
            valueRange = 0.6f..1.4f,
            onValueChangeFinished = { update { it.copy(mangaTextScale = size) } }
        )
    }
}
