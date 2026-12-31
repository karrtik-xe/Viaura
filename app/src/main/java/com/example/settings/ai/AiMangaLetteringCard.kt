package com.example.ui.components

import android.graphics.Typeface
import android.widget.Toast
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiFeaturesSettings
import com.example.ai.MangaFontStyle
import com.example.player.SubtitleFontManager
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentSkyBlue
import java.io.File
import kotlin.math.roundToInt

/**
 * Font and text size of translated manga lettering.
 * Feature: Manga translation settings. Entry point: AiMangaTranslateSettingsSection.kt.
 * Documented in: brain/categories/settings.md.
 */
@Composable
internal fun AiMangaLetteringCard(
    settings: AiFeaturesSettings,
    isDark: Boolean,
    primaryText: Color,
    secondaryText: Color,
    borderColor: Color,
    update: ((AiFeaturesSettings) -> AiFeaturesSettings) -> Unit
) {
    val context = LocalContext.current
    var size by remember(settings.mangaTextScale) { mutableFloatStateOf(settings.mangaTextScale) }
    var showPicker by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val uploaded = remember(revision) { SubtitleFontManager.getInstalledFonts(context, includeVideoExtracted = false) }
    val selectedFile = MangaFontStyle.uploadedName(settings.mangaFontId)

    @Composable
    fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) AccentSkyBlue.copy(alpha = 0.22f) else Color.Transparent)
                .border(1.dp, if (selected) AccentSkyBlue else borderColor, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(label, fontSize = 11.5.sp, color = if (selected) AccentSkyBlue else primaryText)
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Text("Translated Text Font", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MangaFontStyle.entries.forEach { font ->
                Chip(font.label, font.id == settings.mangaFontId) { update { it.copy(mangaFontId = font.id) } }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Uploaded Fonts", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryText)
        Text("Letters a font does not have are drawn with the phone's font", fontSize = 11.sp, color = secondaryText)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("+ Upload font", false) { showPicker = true }
            uploaded.forEach { file ->
                Chip(file.nameWithoutExtension, file.name == selectedFile) {
                    update { it.copy(mangaFontId = MangaFontStyle.uploadedId(file.name)) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Text Size Style", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = primaryText)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Like original text", settings.mangaMatchOriginalSize) { update { it.copy(mangaMatchOriginalSize = true) } }
            Chip("Fill the bubble", !settings.mangaMatchOriginalSize) { update { it.copy(mangaMatchOriginalSize = false) } }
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

    if (showPicker) {
        FloatingDirectoryPickerSheet(
            action = DirectoryPickerAction.IMPORT_SETTINGS,
            itemCount = 1,
            itemDescription = "Font file (.ttf / .otf)",
            isDark = isDark,
            customTitle = "Select Font .ttf / .otf File",
            customActionLabel = "Select",
            allowedFileExtensions = setOf("ttf", "otf"),
            onFileSelected = { file ->
                showPicker = false
                runCatching {
                    require(file.length() in 100..(30L * 1024 * 1024)) { "Font file must be under 30 MB" }
                    Typeface.createFromFile(file)
                    file.copyTo(File(SubtitleFontManager.getSubFontsDir(context), file.name), overwrite = true)
                    SubtitleFontManager.markUserUploadedFont(context, file.name)
                }.onSuccess {
                    revision++
                    update { it.copy(mangaFontId = MangaFontStyle.uploadedId(file.name)) }
                }.onFailure {
                    Toast.makeText(context, "Could not add this font file", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { showPicker = false }
        )
    }
}
