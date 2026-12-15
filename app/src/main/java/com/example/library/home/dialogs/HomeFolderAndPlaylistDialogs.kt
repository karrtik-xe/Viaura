package com.example.ui.screens

/**
 * Liquid glass dialogs for folder creation, last-watched quick resume, rename, and delete confirmation.
 * Feature: Home Library Dialogs. Entry point: HomeScreen (library/home/HomeLibraryScreen.kt).
 * Documented in: brain/categories/library-home-and-scan.md.
 */

import com.example.ui.components.ViauraOutlinedTextField
import com.example.ui.theme.Neutral
import com.example.ui.components.LocalPanelTransparency
import com.example.ui.components.glassPanelColor
import com.example.ui.components.StyledIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassDialog
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import com.example.ui.theme.DarkGlassBorder
import com.example.ui.theme.DarkTextPrimary
import com.example.ui.theme.DarkTextSecondary
import com.example.ui.theme.LightGlassBorder
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary

@Composable
fun CreateFolderDialog(
    isDark: Boolean,
    transparencyPercent: Float = 65f,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var folderName by remember { mutableStateOf("") }
    val categories = listOf("Movies", "Anime", "Series", "Screen Recordings", "Downloads", "Family", "Clips")
    var selectedCategory by remember { mutableStateOf("") }

    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val alphaRatio = (transparencyPercent / 100f).coerceIn(0.15f, 1.0f)
    val inputContainerColor = if (isDark) {
        Neutral.D0F172A.copy(alpha = (0.25f + 0.45f * alphaRatio).coerceIn(0.15f, 0.85f))
    } else {
        Neutral.FFFFFF.copy(alpha = (0.30f + 0.50f * alphaRatio).coerceIn(0.20f, 0.85f))
    }

    LiquidGlassDialog(
        isDark = isDark,
        onDismissRequest = onDismiss
    ) {
        LiquidGlassCard(
            isDark = isDark,
            transparencyPercent = transparencyPercent,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(AccentGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                                imageVector = Icons.Outlined.CreateNewFolder,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "New Custom Folder",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText
                        )
                        Text(
                            text = "Organize videos in your library",
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Folder Name input
                Text(
                    text = "Folder Name",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentSkyBlue
                )
                Spacer(modifier = Modifier.height(6.dp))

                ViauraOutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = "Folder name",
                    placeholder = "e.g. My Favorites",
                    isDark = isDark,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Category presets
                Text(
                    text = "Quick Suggestion",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentSkyBlue
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.take(3).forEach { cat ->
                        val isSelected = selectedCategory == cat || folderName.equals(cat, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) AccentSkyBlue.copy(alpha = 0.25f) else (if (isDark) Neutral.D1E293B else Neutral.E2E8F0))
                                .border(1.dp, if (isSelected) AccentSkyBlue else borderColor, RoundedCornerShape(8.dp))
                                .clickable {
                                    selectedCategory = cat
                                    folderName = cat
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = cat,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) AccentSkyBlue else primaryText
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.60f) else Neutral.E2E8F0)
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .clickable { onDismiss() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryText
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1.2f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (folderName.isNotBlank()) AccentGradient else Brush.linearGradient(listOf(Neutral.S64748B, Neutral.S475569)))
                            .clickable(enabled = folderName.isNotBlank()) {
                                onCreate(folderName.trim())
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Create",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

/**
 * Liquid Glass Quick Resume Dialog
 */
@Composable
fun LastWatchedResumeDialog(
    isDark: Boolean,
    transparencyPercent: Float = 65f,
    lastRecord: com.example.util.VideoPlaybackRecord? = null,
    onDismiss: () -> Unit,
    onResumePlay: () -> Unit
) {
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary
    val secondaryText = if (isDark) DarkTextSecondary else LightTextSecondary
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder

    val displayTitle = lastRecord?.title?.ifBlank { "Sample Video" } ?: "Sample Video"
    val posFormatted = lastRecord?.formattedPosition ?: "00:00"
    val durFormatted = lastRecord?.formattedDuration ?: "00:00"
    val percent = ((lastRecord?.progressFraction ?: 0f) * 100).toInt()

    LiquidGlassDialog(
        isDark = isDark,
        onDismissRequest = onDismiss
    ) {
        LiquidGlassCard(
            isDark = isDark,
            transparencyPercent = transparencyPercent,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(AccentGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        StyledIcon(
                                imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Resume Playback",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText
                        )
                        Text(
                            text = "Continue where you left off",
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.50f) else Neutral.F1F5F9.copy(alpha = 0.60f))
                        .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                        .padding(14.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Movie,
                                contentDescription = null,
                                tint = AccentSkyBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = displayTitle,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (lastRecord != null && lastRecord.positionMs > 0L) {
                                "Stopped at $posFormatted / $durFormatted ($percent% completed)"
                            } else {
                                "Ready to play from start • Tap Resume to watch"
                            },
                            fontSize = 11.5.sp,
                            color = secondaryText
                        )

                        if (lastRecord != null && lastRecord.progressFraction > 0f) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isDark) Neutral.D334155 else Neutral.E2E8F0)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(lastRecord.progressFraction)
                                        .background(AccentSkyBlue)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isDark) Neutral.D1E293B.copy(alpha = 0.60f) else Neutral.E2E8F0)
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .clickable { onDismiss() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Close",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryText
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1.3f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentGradient)
                            .clickable { onResumePlay() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StyledIcon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (lastRecord != null && lastRecord.positionMs > 0L) "Resume Play" else "Play Video",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Selection Mode Top & Bottom Floating Bars & Action Sheet
// ---------------------------------------------------------------------------


@Composable
fun RenameDialog(
    title: String,
    initialText: String,
    isDark: Boolean,
    alphaRatio: Float,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var textValue by remember { mutableStateOf(initialText) }
    val dialogBg = glassPanelColor(isDark, LocalPanelTransparency.current)
    val borderColor = if (isDark) DarkGlassBorder else LightGlassBorder
    val primaryText = if (isDark) DarkTextPrimary else LightTextPrimary

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .clip(RoundedCornerShape(26.dp))
                .background(dialogBg)
                .border(1.5.dp, AccentGradient, RoundedCornerShape(26.dp))
                .padding(22.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(AccentSkyBlue.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    StyledIcon(
                        drawableRes = R.drawable.viaura_pen_2,
                        contentDescription = null,
                        tint = AccentSkyBlue,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryText
                )

                Spacer(modifier = Modifier.height(16.dp))

                ViauraOutlinedTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    label = title,
                    isDark = isDark,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) Neutral.D1E293B else Neutral.E2E8F0)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(AccentGradient)
                            .clickable(enabled = textValue.isNotBlank()) {
                                onConfirm(textValue.trim())
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Rename",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteConfirmDialog(
    title: String,
    message: String,
    isDark: Boolean,
    alphaRatio: Float,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    itemNames: List<String> = emptyList(),
    confirmLabel: String = if (title.startsWith("Clear")) "Clear" else "Delete"
) {
    // Always a bottom sheet now (never a centered dialog).
    com.example.ui.components.DeleteConfirmSheet(
        title = title,
        message = message,
        itemNames = itemNames,
        isDark = isDark,
        confirmLabel = confirmLabel,
        onDismiss = onDismiss,
        onConfirm = onConfirm
    )
}

/**
 * Slash Search Finder Content for /<playlist_or_folder_name>
 */
