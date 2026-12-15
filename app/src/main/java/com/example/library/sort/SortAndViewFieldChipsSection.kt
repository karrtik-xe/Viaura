package com.example.ui.components



import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp


/**
 * Expandable card-fields chip grid section extracted from [SortAndViewOptionsPopup].
 * Feature: Library sort and view options popup (`SortAndViewOptionsPopup`).
 * Entry point: `library/sort/SortAndViewOptionsPopup.kt`.
 * Documented in: `brain/categories/library-home-and-scan.md`.
 */
@Composable
internal fun SortAndViewFieldsChipsSection(
    isFieldsExpanded: Boolean,
    isOnlineVideoFolder: Boolean,
    isDownloadsMode: Boolean,
    isOnlineAudioFolder: Boolean,
    isRecentsMode: Boolean,
    isOnlinePlaylist: Boolean,
    isInsideFolder: Boolean,
    isMusicMode: Boolean,
    visibleFields: VisibleFields,
    onVisibleFieldsChange: (VisibleFields) -> Unit,
) {
    AnimatedVisibility(
        visible = isFieldsExpanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isOnlineVideoFolder) {
                // ONLINE VIDEO FOLDER: Thumbnails, Duration, Date, Progress Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FieldChip(
                        label = "Thumbnails",
                        isActive = visibleFields.showThumbnails,
                        modifier = Modifier.weight(1.15f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showThumbnails = !visibleFields.showThumbnails)) }
                    )
                    FieldChip(
                        label = "Duration",
                        isActive = visibleFields.showDuration,
                        modifier = Modifier.weight(1.0f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FieldChip(
                        label = "Date",
                        isActive = visibleFields.showDate,
                        modifier = Modifier.weight(0.9f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                    )
                    FieldChip(
                        label = "Progress Bar",
                        isActive = visibleFields.showProgressBar,
                        modifier = Modifier.weight(1.35f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showProgressBar = !visibleFields.showProgressBar)) }
                    )
                }
                if (isDownloadsMode) {
                    // Downloads: video subtitle indicator + audio lyrics indicator
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Subtitle Indicator",
                            isActive = visibleFields.showSubtitleIndicator,
                            modifier = Modifier.weight(1.55f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showSubtitleIndicator = !visibleFields.showSubtitleIndicator)) }
                        )
                        FieldChip(
                            label = "Lyrics",
                            isActive = visibleFields.showLyrics,
                            modifier = Modifier.weight(1.0f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showLyrics = !visibleFields.showLyrics)) }
                        )
                    }
                }
            } else if (isOnlineAudioFolder) {
                // ONLINE AUDIO FOLDER:
                // Keep ONLY: Thumbnails, Duration, Date, Progress Bar
                // COMPLETELY REMOVE: Size, Path, Subtitle Indicator, Framerate, Resolution, Video Count, New Badge, Full Name
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FieldChip(
                        label = "Thumbnails",
                        isActive = visibleFields.showThumbnails,
                        modifier = Modifier.weight(1.15f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showThumbnails = !visibleFields.showThumbnails)) }
                    )
                    FieldChip(
                        label = "Duration",
                        isActive = visibleFields.showDuration,
                        modifier = Modifier.weight(1.0f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FieldChip(
                        label = "Date",
                        isActive = visibleFields.showDate,
                        modifier = Modifier.weight(0.9f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                    )
                    FieldChip(
                        label = "Progress Bar",
                        isActive = visibleFields.showProgressBar,
                        modifier = Modifier.weight(1.35f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showProgressBar = !visibleFields.showProgressBar)) }
                    )
                }
            } else if (isRecentsMode) {
                // RECENT HISTORY (video & audio side): Thumbnails, Duration, Date, Progress Bar, Path
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FieldChip(
                        label = "Thumbnails",
                        isActive = visibleFields.showThumbnails,
                        modifier = Modifier.weight(1.15f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showThumbnails = !visibleFields.showThumbnails)) }
                    )
                    FieldChip(
                        label = "Duration",
                        isActive = visibleFields.showDuration,
                        modifier = Modifier.weight(1.0f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                    )
                    FieldChip(
                        label = "Date",
                        isActive = visibleFields.showDate,
                        modifier = Modifier.weight(0.9f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FieldChip(
                        label = "Progress Bar",
                        isActive = visibleFields.showProgressBar,
                        modifier = Modifier.weight(1.35f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showProgressBar = !visibleFields.showProgressBar)) }
                    )
                    FieldChip(
                        label = "Path",
                        isActive = visibleFields.showPath,
                        modifier = Modifier.weight(0.9f),
                        onClick = { onVisibleFieldsChange(visibleFields.copy(showPath = !visibleFields.showPath)) }
                    )
                }
            } else if (isOnlinePlaylist) {
                // SECTIONS 11 & 12: ONLINE PLAYLISTS
                if (!isInsideFolder) {
                    if (isMusicMode) {
                        // 12. ONLINE PLAYLIST (AUDIO) - Root / Folder View
                        // Fields: Total Media, Total Duration, Date
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FieldChip(
                                label = "Total Media",
                                isActive = visibleFields.showVideoCount,
                                modifier = Modifier.weight(1.1f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showVideoCount = !visibleFields.showVideoCount)) }
                            )
                            FieldChip(
                                label = "Total Duration",
                                isActive = visibleFields.showDuration,
                                modifier = Modifier.weight(1.25f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                            )
                            FieldChip(
                                label = "Date",
                                isActive = visibleFields.showDate,
                                modifier = Modifier.weight(0.85f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                            )
                        }
                    } else {
                        // 11. ONLINE PLAYLIST (VIDEO) - Root / Folder View
                        // Fields: Total Media, Total Duration, Date, Resolution
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FieldChip(
                                label = "Total Media",
                                isActive = visibleFields.showVideoCount,
                                modifier = Modifier.weight(1f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showVideoCount = !visibleFields.showVideoCount)) }
                            )
                            FieldChip(
                                label = "Total Duration",
                                isActive = visibleFields.showDuration,
                                modifier = Modifier.weight(1.2f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FieldChip(
                                label = "Date",
                                isActive = visibleFields.showDate,
                                modifier = Modifier.weight(0.85f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                            )
                            FieldChip(
                                label = "Resolution",
                                isActive = visibleFields.showResolution,
                                modifier = Modifier.weight(1.15f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showResolution = !visibleFields.showResolution)) }
                            )
                        }
                    }
                } else {
                    if (isMusicMode) {
                        // 12. ONLINE PLAYLIST (AUDIO) - Inside Playlist (Audio Files)
                        // Fields: Thumbnails, Duration, Extension (lyrics), Date, Audio Type, Progress Bar, Path
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FieldChip(
                                label = "Thumbnails",
                                isActive = visibleFields.showThumbnails,
                                modifier = Modifier.weight(1.25f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showThumbnails = !visibleFields.showThumbnails)) }
                            )
                            FieldChip(
                                label = "Duration",
                                isActive = visibleFields.showDuration,
                                modifier = Modifier.weight(1.05f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                            )
                            FieldChip(
                                label = "Extension",
                                isActive = visibleFields.showExtension,
                                modifier = Modifier.weight(1.05f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showExtension = !visibleFields.showExtension)) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FieldChip(
                                label = "Date",
                                isActive = visibleFields.showDate,
                                modifier = Modifier.weight(0.9f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                            )
                            FieldChip(
                                label = "Audio Type",
                                isActive = visibleFields.showAudioType,
                                modifier = Modifier.weight(1.15f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showAudioType = !visibleFields.showAudioType)) }
                            )
                            FieldChip(
                                label = "Progress Bar",
                                isActive = visibleFields.showProgressBar,
                                modifier = Modifier.weight(1.3f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showProgressBar = !visibleFields.showProgressBar)) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FieldChip(
                                label = "Path",
                                isActive = visibleFields.showPath,
                                modifier = Modifier.weight(1f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showPath = !visibleFields.showPath)) }
                            )
                        }
                    } else {
                        // 11. ONLINE PLAYLIST (VIDEO) - Inside Playlist (Video Files)
                        // Fields: Thumbnails, Duration, Framerate, Date, Resolution, Progress Bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FieldChip(
                                label = "Thumbnails",
                                isActive = visibleFields.showThumbnails,
                                modifier = Modifier.weight(1.25f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showThumbnails = !visibleFields.showThumbnails)) }
                            )
                            FieldChip(
                                label = "Duration",
                                isActive = visibleFields.showDuration,
                                modifier = Modifier.weight(1.05f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                            )
                            FieldChip(
                                label = "Framerate",
                                isActive = visibleFields.showFramerate,
                                modifier = Modifier.weight(1.05f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showFramerate = !visibleFields.showFramerate)) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FieldChip(
                                label = "Date",
                                isActive = visibleFields.showDate,
                                modifier = Modifier.weight(0.85f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                            )
                            FieldChip(
                                label = "Resolution",
                                isActive = visibleFields.showResolution,
                                modifier = Modifier.weight(1.15f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showResolution = !visibleFields.showResolution)) }
                            )
                            FieldChip(
                                label = "Progress Bar",
                                isActive = visibleFields.showProgressBar,
                                modifier = Modifier.weight(1.35f),
                                onClick = { onVisibleFieldsChange(visibleFields.copy(showProgressBar = !visibleFields.showProgressBar)) }
                            )
                        }
                    }
                }
            } else if (!isInsideFolder) {
                // ROOT / FOLDER VIEWS:
                // Section 1 (Home Video), Section 2 (Home Audio), Section 5 Root (Playlist Video),
                // Section 6 Root (Playlist Audio), Section 8 (Online Audio), Recents Root
                if (isMusicMode) {
                    // SECTIONS 2, 6 (Root), 8: AUDIO FOLDERS / ROOT
                    // Fields: Path, Total Media, Total Duration, Folder Size, Date
                    // HATAO: Full Name, Resolution, New Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Path",
                            isActive = visibleFields.showPath,
                            modifier = Modifier.weight(0.85f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showPath = !visibleFields.showPath)) }
                        )
                        FieldChip(
                            label = "Total Media",
                            isActive = visibleFields.showVideoCount,
                            modifier = Modifier.weight(1.25f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showVideoCount = !visibleFields.showVideoCount)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Total Duration",
                            isActive = visibleFields.showDuration,
                            modifier = Modifier.weight(1.35f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                        )
                        FieldChip(
                            label = "Folder Size",
                            isActive = visibleFields.showSize,
                            modifier = Modifier.weight(1.15f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showSize = !visibleFields.showSize)) }
                        )
                        FieldChip(
                            label = "Date",
                            isActive = visibleFields.showDate,
                            modifier = Modifier.weight(0.8f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                        )
                    }
                } else {
                    // SECTIONS 1, 5 (Root), 7: VIDEO FOLDERS / ROOT (and Recents Root)
                    // Fields: Path, Total Media, Total Duration, Folder Size, Date, Resolution
                    // HATAO: Full Name, New Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Path",
                            isActive = visibleFields.showPath,
                            modifier = Modifier.weight(0.85f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showPath = !visibleFields.showPath)) }
                        )
                        FieldChip(
                            label = "Total Media",
                            isActive = visibleFields.showVideoCount,
                            modifier = Modifier.weight(1.25f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showVideoCount = !visibleFields.showVideoCount)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Total Duration",
                            isActive = visibleFields.showDuration,
                            modifier = Modifier.weight(1.35f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                        )
                        FieldChip(
                            label = "Folder Size",
                            isActive = visibleFields.showSize,
                            modifier = Modifier.weight(1.15f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showSize = !visibleFields.showSize)) }
                        )
                        FieldChip(
                            label = "Date",
                            isActive = visibleFields.showDate,
                            modifier = Modifier.weight(0.8f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Resolution",
                            isActive = visibleFields.showResolution,
                            modifier = Modifier.weight(1.2f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showResolution = !visibleFields.showResolution)) }
                        )
                    }
                }
            } else {
                // INSIDE FOLDER / ITEM VIEWS:
                // Section 3 (Video Inside), Section 4 (Audio Inside), Section 5 Inside (Playlist Video),
                // Section 6 Inside (Playlist Audio), Section 10 (Online Audio Inside), Recents Items
                if (isMusicMode) {
                    // SECTIONS 4, 6 (Inside), 10: AUDIO FILES
                    // Fields: Thumbnails, Duration, Lyrics, Date, Size, Audio Type (stereo etc), Progress Bar, Path
                    // HATAO: Full Name
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Thumbnails",
                            isActive = visibleFields.showThumbnails,
                            modifier = Modifier.weight(1.25f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showThumbnails = !visibleFields.showThumbnails)) }
                        )
                        FieldChip(
                            label = "Duration",
                            isActive = visibleFields.showDuration,
                            modifier = Modifier.weight(1.05f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                        )
                        FieldChip(
                            label = "Lyrics",
                            isActive = visibleFields.showLyrics,
                            modifier = Modifier.weight(1.05f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showLyrics = !visibleFields.showLyrics)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Date",
                            isActive = visibleFields.showDate,
                            modifier = Modifier.weight(0.9f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                        )
                        FieldChip(
                            label = "Size",
                            isActive = visibleFields.showSize,
                            modifier = Modifier.weight(0.9f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showSize = !visibleFields.showSize)) }
                        )
                        FieldChip(
                            label = "Audio Type",
                            isActive = visibleFields.showAudioType,
                            modifier = Modifier.weight(1.15f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showAudioType = !visibleFields.showAudioType)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Progress Bar",
                            isActive = visibleFields.showProgressBar,
                            modifier = Modifier.weight(1.3f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showProgressBar = !visibleFields.showProgressBar)) }
                        )
                        FieldChip(
                            label = "Path",
                            isActive = visibleFields.showPath,
                            modifier = Modifier.weight(0.9f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showPath = !visibleFields.showPath)) }
                        )
                        FieldChip(
                            label = "Extension",
                            isActive = visibleFields.showAudioExtension,
                            modifier = Modifier.weight(1.1f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showAudioExtension = !visibleFields.showAudioExtension)) }
                        )
                    }
                } else {
                    // SECTIONS 3, 5 (Inside), 9: VIDEO FILES (and Recents Items)
                    // Fields: Thumbnails, Duration, Extension, Subtitle Indicator, Framerate, Date, Size, Resolution, Progress Bar, Path
                    // HATAO: Full Name
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Thumbnails",
                            isActive = visibleFields.showThumbnails,
                            modifier = Modifier.weight(1.25f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showThumbnails = !visibleFields.showThumbnails)) }
                        )
                        FieldChip(
                            label = "Duration",
                            isActive = visibleFields.showDuration,
                            modifier = Modifier.weight(1.05f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showDuration = !visibleFields.showDuration)) }
                        )
                        FieldChip(
                            label = "Extension",
                            isActive = visibleFields.showExtension,
                            modifier = Modifier.weight(1.05f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showExtension = !visibleFields.showExtension)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Subtitle Indicator",
                            isActive = visibleFields.showSubtitleIndicator,
                            modifier = Modifier.weight(1.55f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showSubtitleIndicator = !visibleFields.showSubtitleIndicator)) }
                        )
                        FieldChip(
                            label = "Framerate",
                            isActive = visibleFields.showFramerate,
                            modifier = Modifier.weight(1.1f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showFramerate = !visibleFields.showFramerate)) }
                        )
                        FieldChip(
                            label = "Date",
                            isActive = visibleFields.showDate,
                            modifier = Modifier.weight(0.8f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showDate = !visibleFields.showDate)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Size",
                            isActive = visibleFields.showSize,
                            modifier = Modifier.weight(0.9f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showSize = !visibleFields.showSize)) }
                        )
                        FieldChip(
                            label = "Resolution",
                            isActive = visibleFields.showResolution,
                            modifier = Modifier.weight(1.15f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showResolution = !visibleFields.showResolution)) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FieldChip(
                            label = "Progress Bar",
                            isActive = visibleFields.showProgressBar,
                            modifier = Modifier.weight(1.4f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showProgressBar = !visibleFields.showProgressBar)) }
                        )
                        FieldChip(
                            label = "Path",
                            isActive = visibleFields.showPath,
                            modifier = Modifier.weight(0.9f),
                            onClick = { onVisibleFieldsChange(visibleFields.copy(showPath = !visibleFields.showPath)) }
                        )
                    }
                }
            }
        }
    }
}
