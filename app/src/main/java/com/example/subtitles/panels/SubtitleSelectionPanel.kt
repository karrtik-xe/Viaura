package com.example.ui.components

import androidx.compose.runtime.key
import com.example.ui.theme.Neutral

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.theme.AccentSkyBlue
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.player.PlayerMediaTrack
import com.example.ai.AiFeaturesSettingsStore
import com.example.ai.TrackTranslationStatus
import com.example.subtitles.generate.TrackGenerationStatus
import com.example.R
import java.io.File


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SubtitleSelectionPanel(
    videoTitle: String = "",
    subtitleTracks: List<PlayerMediaTrack>,
    selectedTrackId: Int,
    secondaryTrackId: Int = 0,
    lastTouchedTrackId: Int = 0,
    isSubtitleVisible: Boolean,
    isLandscape: Boolean,
    glassBlurTransparency: Float = 85f,
    showMediaInfo: Boolean = true,
    onSelectTrack: (Int) -> Unit,
    onSelectSecondaryTrack: (Int) -> Unit = {},
    onSelectTrackWithCascade: ((Int) -> Unit)? = null,
    onSelectSubtitleTracks: ((primaryId: Int, secondaryId: Int) -> Unit)? = null,
    onLastTouchedTrackIdChange: ((Int) -> Unit)? = null,
    onRemoveTrack: ((Int) -> Unit)? = null,
    onToggleVisibility: () -> Unit,
    onImportSubtitle: () -> Unit,
    onPasteSubtitle: () -> Unit = {},
    onSelectSubtitleFile: ((File) -> Unit)? = null,
    onShowNotification: (String) -> Unit = {},
    onOpenSubtitleDelay: () -> Unit = {},
    onOpenSubtitleStyle: () -> Unit = {},
    translationStatusByTrackId: Map<Int, TrackTranslationStatus> = emptyMap(),
    generationStatusByTrackId: Map<Int, TrackGenerationStatus> = emptyMap(),
    isSubtitleDelayActive: Boolean = false,
    isSubtitleStyleActive: Boolean = false,
    onStartGenerate: () -> Unit = {},
    onCancelGenerate: () -> Unit = {},
    onStartTranslate: (Int) -> Unit = {},
    onTranslateSubtitleTrack: suspend (Int, (Int) -> Unit) -> Result<Int> = { _, _ ->
        Result.failure(IllegalStateException("Subtitle translation is not connected"))
    },
    onDismissRequest: () -> Unit
) {
    var isSearchMode by remember { mutableStateOf(false) }
    // One search screen: show name + season + episode + language(s). The search button / keyboard search key bumps
    // [searchNonce], which re-runs the on-device search and the online search together.
    val searchPanelContext = LocalContext.current
    val searchState = remember(videoTitle) { SubtitleSearchState(searchPanelContext.applicationContext, videoTitle) }
    val searchScope = rememberCoroutineScope()
    var searchNonce by remember { mutableStateOf(0) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var languagesBeforeSheet by remember { mutableStateOf<List<String>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var foundSubtitleFiles by remember { mutableStateOf<List<File>>(emptyList()) }

    // Remember user's expand/collapse choice for each subtitle section across opens/restarts.
    var isEmbeddedExpanded by remember {
        mutableStateOf(TrackSectionExpandPrefs.isExpanded(searchPanelContext, "sub_embedded", true))
    }
    var isUploadedExpanded by remember {
        mutableStateOf(TrackSectionExpandPrefs.isExpanded(searchPanelContext, "sub_uploaded", true))
    }
    var isImportantExpanded by remember {
        mutableStateOf(TrackSectionExpandPrefs.isExpanded(searchPanelContext, "sub_important", true))
    }
    var isGeneratedExpanded by remember {
        mutableStateOf(TrackSectionExpandPrefs.isExpanded(searchPanelContext, "sub_generated", true))
    }
    var isFilesExpanded by remember { mutableStateOf(true) }
    var isOnlineExpanded by remember { mutableStateOf(false) }

    // ---- AI Subtitle Translate (real pipeline) ----
    val aiTranslateContext = androidx.compose.ui.platform.LocalContext.current
    var aiSettingsSnapshot by remember { mutableStateOf(AiFeaturesSettingsStore.load(aiTranslateContext)) }
    LaunchedEffect(Unit) { aiSettingsSnapshot = AiFeaturesSettingsStore.load(aiTranslateContext) }
    val aiTranslateReady = aiSettingsSnapshot.aiFeaturesEnabled &&
        aiSettingsSnapshot.subtitleTranslateEnabled &&
        aiSettingsSnapshot.hasUsableModel

    // On-device search (runs when the search screen opens and whenever the search button is pressed)
    LaunchedEffect(isSearchMode, searchNonce) {
        if (isSearchMode) {
            isSearching = true
            try {
                foundSubtitleFiles = searchLocalDeviceSubtitles(
                    query = searchState.query,
                    videoTitle = videoTitle,
                    season = searchState.seasonNumber,
                    episode = searchState.episodeNumber,
                    languages = searchState.languages
                )
            } finally {
                isSearching = false
            }
        }
    }
    // Online search (all providers, every selected language)
    LaunchedEffect(isSearchMode, searchNonce) {
        if (isSearchMode) {
            try {
                searchState.searchOnline()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                onShowNotification("Search failed: ${t.message}")
            }
        }
    }
    val runSearch: () -> Unit = {
        if (searchState.query.isBlank()) {
            onShowNotification("Type a show or movie name first")
        } else {
            searchNonce += 1
        }
    }

    PlayerGlassModalSheet(
        panelKey = "subtitles",
        isLandscape = isLandscape,
        heightFraction = if (isSearchMode) 0.84f else 0.58f,
        glassBlurTransparency = glassBlurTransparency,
        onDismissRequest = onDismissRequest,
        headerCustomRow = {
            if (isSearchMode) {
                // Search header: back, language (opens a sheet), show name, search button + Season / Episode
                SubtitleSearchHeader(
                    state = searchState,
                    onBack = { isSearchMode = false },
                    onOpenLanguages = {
                        languagesBeforeSheet = searchState.langCodes
                        showLanguageSheet = true
                    },
                    onSearch = runSearch
                )
            } else {
                // Standard Header matching User's Exact Screenshot:
                // Left: "+ Add external subtitles"
                // Right: [Search Icon] [Palette Icon] [Time Adjust Icon]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Clickable + Add external subtitles (Tap opens file tree, Long-press pastes from clipboard)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = {
                                    onImportSubtitle()
                                    onDismissRequest()
                                },
                                onLongClick = {
                                    onPasteSubtitle()
                                }
                            )
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StyledIcon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add external subtitles",
                            tint = NormalItemColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Add external subtitles",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = NormalItemColor
                        )
                    }

                    // Right: Action Icons (Search, Palette, Time Adjust)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // 1. Search button (Auto-fills file name and scans all folders)
                        IconButton(
                            onClick = { isSearchMode = true },
                            modifier = Modifier.size(34.dp)
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Search Matching Subtitles",
                                tint = NormalItemColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // 1.25 Generate Subtitles button (clean icon only — spinning ring lives on the generated subtitle row)
                        val activeGeneration = generationStatusByTrackId.values
                            .filterIsInstance<TrackGenerationStatus.Generating>()
                            .firstOrNull()
                        IconButton(
                            onClick = {
                                if (activeGeneration != null) {
                                    onCancelGenerate()
                                } else {
                                    onStartGenerate()
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            StyledIcon(
                                drawableRes = R.drawable.viaura_generate_subtitle,
                                contentDescription = if (activeGeneration != null) "Cancel subtitle generation" else "Generate subtitles",
                                tint = if (activeGeneration != null) AccentSkyBlue else NormalItemColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // 1.5 AI Subtitle Translate button: only visible when AI Features are enabled
                        val isAnyTranslating = translationStatusByTrackId.values.any { it is TrackTranslationStatus.Translating }
                        if (aiSettingsSnapshot.aiFeaturesEnabled) {
                            IconButton(
                                onClick = {
                                    val targetTrackId = lastTouchedTrackId.takeIf { it > 0 } ?: selectedTrackId
                                    when {
                                        !aiTranslateReady -> onShowNotification("Configure AI Subtitle Translate in Settings > Advanced first")
                                        targetTrackId <= 0 -> onShowNotification("Select a subtitle track to translate")
                                        else -> onStartTranslate(targetTrackId)
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_aitranslate,
                                    contentDescription = "AI Subtitle Translate",
                                    tint = when {
                                        isAnyTranslating -> AccentSkyBlue
                                        aiTranslateReady -> NormalItemColor
                                        else -> NormalItemColor.copy(alpha = 0.4f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // 2. Palette / Subtitle Style button. Reuse the existing
                        // right-side subtitle panel host; do not create another sheet here.
                        // Hidden for an image/bitmap-based track (PGS, VobSub, DVB, CEA-608/708,
                        // ARIB B24, ...) since there is no text style to edit on those at all.
                        val styleButtonTargetTrack = subtitleTracks.firstOrNull {
                            it.id == (selectedTrackId.takeIf { id -> id > 0 } ?: lastTouchedTrackId)
                        }
                        if (!isImageBasedSubtitleTrack(styleButtonTargetTrack)) {
                            IconButton(
                                onClick = { onOpenSubtitleStyle() },
                                modifier = Modifier.size(34.dp)
                            ) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Palette,
                                    contentDescription = "Subtitle Style & Colors",
                                    tint = if (isSubtitleStyleActive) AccentSkyBlue else NormalItemColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // 3. Time Adjust / Sync button (Stopwatch Icon)
                        IconButton(
                            onClick = {
                                onOpenSubtitleDelay()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Timelapse,
                                contentDescription = "Subtitle Time Adjust",
                                tint = if (isSubtitleDelayActive) AccentSkyBlue else NormalItemColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    ) {
        if (isSearchMode) {
            SubtitleSearchResultsListSection(
                searchState = searchState,
                foundSubtitleFiles = foundSubtitleFiles,
                isSearching = isSearching,
                isFilesExpanded = isFilesExpanded,
                onToggleFilesExpanded = { isFilesExpanded = !isFilesExpanded },
                isOnlineExpanded = isOnlineExpanded,
                onToggleOnlineExpanded = { isOnlineExpanded = !isOnlineExpanded },
                searchScope = searchScope,
                onImportSubtitle = onImportSubtitle,
                onSelectSubtitleFile = onSelectSubtitleFile,
                onShowNotification = onShowNotification,
                onDismissRequest = onDismissRequest,
            )
        } else {
            // AI-translated tracks move into "Translated Subtitles" IMMEDIATELY when translating starts
            // (exact same UX as "Generated Subtitles"), with the spinning ring at the right edge.
            val importantTrackIds = translationStatusByTrackId
                .filterValues { it is TrackTranslationStatus.Translating || it is TrackTranslationStatus.Completed }
                .keys
            val generatedTrackIds = generationStatusByTrackId.keys
            val rawImportantTracks = subtitleTracks.filter { it.id in importantTrackIds && it.id !in generatedTrackIds }
            val rawGeneratedTracks = subtitleTracks.filter { it.id in generatedTrackIds }
            val rawEmbeddedTracks = subtitleTracks.filter { !it.isExternal && it.id !in importantTrackIds && it.id !in generatedTrackIds }
            val rawUploadedTracks = subtitleTracks.filter { it.isExternal && it.id !in importantTrackIds && it.id !in generatedTrackIds }

            // NOTE: selection highlighting reflects the active player state and ensures
            // external/uploaded tracks are reliably highlighted when active.
            val isPrimaryTrack = { trackId: Int ->
                selectedTrackId > 0 && selectedTrackId == trackId
            }
            val isSecondaryTrack = { trackId: Int ->
                secondaryTrackId > 0 && secondaryTrackId == trackId
            }
            val isTrackActive = { trackId: Int -> isPrimaryTrack(trackId) || isSecondaryTrack(trackId) }

            // Retain ALL tracks exposing genuine distinct subtitle streams (never deduplicate by title/name)
            val importantTracks = remember(rawImportantTracks) {
                rawImportantTracks.distinctBy { it.id }
            }
            val generatedTracks = remember(rawGeneratedTracks) {
                rawGeneratedTracks.distinctBy { it.id }
            }
            val embeddedTracks = remember(rawEmbeddedTracks) {
                rawEmbeddedTracks.distinctBy { it.id }
            }
            val uploadedTracks = remember(rawUploadedTracks) {
                rawUploadedTracks.distinctBy { it.id }
            }

            val handleTrackToggle = { track: PlayerMediaTrack, title: String ->
                val trackId = track.id
                val isPrimary = isPrimaryTrack(trackId)
                val isSecondary = isSecondaryTrack(trackId)

                onLastTouchedTrackIdChange?.invoke(trackId)

                val (newPrimary, newSecondary, notificationMsg) = when {
                    isPrimary -> {
                        // CASE: Tapping Primary subtitle unselects it.
                        // If a Secondary subtitle is active, it is immediately promoted to Primary!
                        // Otherwise, subtitles are turned off.
                        if (secondaryTrackId > 0) {
                            val promotedTrack = (rawImportantTracks + rawGeneratedTracks + rawEmbeddedTracks + rawUploadedTracks).firstOrNull { it.id == secondaryTrackId }
                            val promotedTitle = promotedTrack?.title ?: "Track $secondaryTrackId"
                            Triple(secondaryTrackId, 0, "Primary Subtitle: $promotedTitle")
                        } else {
                            Triple(0, 0, "Subtitles Off")
                        }
                    }
                    isSecondary -> {
                        // CASE: Tapping Secondary subtitle unselects it.
                        // Primary remains completely unchanged.
                        Triple(selectedTrackId, 0, "2nd Subtitle unselected: $title")
                    }
                    else -> {
                        // CASE: Tapping an unselected track:
                        // Tapped track becomes Primary.
                        // Previous Primary (if any) becomes Secondary.
                        val oldPrimary = if (selectedTrackId > 0 && selectedTrackId != trackId) selectedTrackId else 0
                        Triple(trackId, oldPrimary, "Primary Subtitle: $title")
                    }
                }

                if (onSelectSubtitleTracks != null) {
                    onSelectSubtitleTracks(newPrimary, newSecondary)
                } else {
                    if ((newPrimary > 0 || newSecondary > 0) && !isSubtitleVisible) {
                        onToggleVisibility()
                    }
                    onSelectSecondaryTrack(newSecondary)
                    onSelectTrack(newPrimary)
                }
                if (notificationMsg.isNotBlank()) {
                    onShowNotification(notificationMsg)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                if (embeddedTracks.isEmpty() && uploadedTracks.isEmpty() && importantTracks.isEmpty() && generatedTracks.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            StyledIcon(
                                imageVector = Icons.Outlined.Subtitles,
                                contentDescription = null,
                                tint = Neutral.S94A3B8,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No subtitle tracks available",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NormalItemColor
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Tap \"+ Add external subtitles\" above to load .srt, .ass, or .vtt subtitles",
                                fontSize = 12.sp,
                                color = SecondaryTextColor,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }

                // 1. EMBEDDED SUBTITLES
                if (embeddedTracks.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    isEmbeddedExpanded = !isEmbeddedExpanded
                                    TrackSectionExpandPrefs.setExpanded(searchPanelContext, "sub_embedded", isEmbeddedExpanded)
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.Subtitles,
                                    contentDescription = null,
                                    tint = ActiveHighlightColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Embedded Subtitles (${embeddedTracks.size})",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NormalItemColor
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Built-in",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SecondaryTextColor
                                )
                                val arrowRotation by animateFloatAsState(
                                    targetValue = if (isEmbeddedExpanded) 180f else 0f,
                                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                                    label = "embeddedArrowRotation"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            isEmbeddedExpanded = !isEmbeddedExpanded
                                            TrackSectionExpandPrefs.setExpanded(searchPanelContext, "sub_embedded", isEmbeddedExpanded)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    StyledIcon(
                                        drawableRes = R.drawable.viaura_list_arrow_down,
                                        contentDescription = if (isEmbeddedExpanded) "Collapse embedded subtitles" else "Expand embedded subtitles",
                                        tint = SecondaryTextColor,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .graphicsLayer { rotationZ = arrowRotation }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        AnimatedVisibility(
                            visible = isEmbeddedExpanded,
                            enter = fadeIn(animationSpec = tween(220)) +
                                    expandVertically(
                                        expandFrom = Alignment.Top,
                                        animationSpec = tween(260, easing = FastOutSlowInEasing)
                                    ),
                            exit = fadeOut(animationSpec = tween(160)) +
                                   shrinkVertically(
                                       shrinkTowards = Alignment.Top,
                                       animationSpec = tween(220, easing = FastOutSlowInEasing)
                                   )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 4.dp))
                            ) {
                                embeddedTracks.forEachIndexed { idx, track ->
                                    val isPrimary = isPrimaryTrack(track.id)
                                    val isSecondary = isSecondaryTrack(track.id)
                                    val isSelected = isPrimary || isSecondary
                                    val isLastTouched = isSelected && (lastTouchedTrackId == track.id)
                                    val selectedColor = if (isSecondary) AccentSkyBlue else ActiveHighlightColor
                                    val selectedBg = if (isSecondary) AccentSkyBlue.copy(alpha = 0.12f) else ActiveItemBg

                                    val langName = if (showMediaInfo) formatLanguageName(track.language) else ""
                                    val cleanTitle = cleanTrackTitle(track.title, "Track ${idx + 1}")
                                    val displayTitle = if (langName.isNotBlank() && !cleanTitle.contains(langName, ignoreCase = true)) {
                                        "$cleanTitle • $langName"
                                    } else {
                                        cleanTitle
                                    }

                                    SelectableTrackItem(
                                        indexNumber = "${idx + 1}:",
                                        primaryTitle = displayTitle,
                                        badgeTag = null,
                                        metadataTags = trackMetadataTags(
                                            track = track,
                                            showMediaInfo = showMediaInfo,
                                            selectionLabel = if (isSecondary) "Secondary" else if (isPrimary) "Primary" else null
                                        ),
                                        isSelected = isSelected,
                                        isSecondary = isSecondary,
                                        isLastTouched = isLastTouched,
                                        selectedColor = selectedColor,
                                        selectedBgColor = selectedBg,
                                        selectionTag = null,
                                        translationStatus = translationStatusByTrackId[track.id] ?: TrackTranslationStatus.Idle,
                                        segmentPosition = segmentPositionFor(idx, embeddedTracks.size),
                                        onClick = {
                                            handleTrackToggle(track, displayTitle)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. TRANSLATED SUBTITLES (AI-translated tracks)
                if (importantTracks.isNotEmpty()) {
                    if (embeddedTracks.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(2.dp))
                            HorizontalDivider(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                thickness = 1.dp,
                                color = Neutral.S94A3B8.copy(alpha = 0.35f)
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    isImportantExpanded = !isImportantExpanded
                                    TrackSectionExpandPrefs.setExpanded(searchPanelContext, "sub_important", isImportantExpanded)
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(
                                    drawableRes = R.drawable.viaura_aitranslate,
                                    contentDescription = null,
                                    tint = AccentSkyBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Translated Subtitles (${importantTracks.size})",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NormalItemColor
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Translate",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SecondaryTextColor
                                )
                                val arrowRotation by animateFloatAsState(
                                    targetValue = if (isImportantExpanded) 180f else 0f,
                                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                                    label = "importantArrowRotation"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            isImportantExpanded = !isImportantExpanded
                                            TrackSectionExpandPrefs.setExpanded(searchPanelContext, "sub_important", isImportantExpanded)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    StyledIcon(
                                        drawableRes = R.drawable.viaura_list_arrow_down,
                                        contentDescription = if (isImportantExpanded) "Collapse translated subtitles" else "Expand translated subtitles",
                                        tint = SecondaryTextColor,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .graphicsLayer { rotationZ = arrowRotation }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        AnimatedVisibility(
                            visible = isImportantExpanded,
                            enter = fadeIn(animationSpec = tween(220)) +
                                    expandVertically(
                                        expandFrom = Alignment.Top,
                                        animationSpec = tween(260, easing = FastOutSlowInEasing)
                                    ),
                            exit = fadeOut(animationSpec = tween(160)) +
                                   shrinkVertically(
                                       shrinkTowards = Alignment.Top,
                                       animationSpec = tween(220, easing = FastOutSlowInEasing)
                                   )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 4.dp))
                            ) {
                                importantTracks.forEachIndexed { idx, track ->
                                    val isPrimary = isPrimaryTrack(track.id)
                                    val isSecondary = isSecondaryTrack(track.id)
                                    val isSelected = isPrimary || isSecondary
                                    val isLastTouched = isSelected && (lastTouchedTrackId == track.id)
                                    val selectedColor = if (isSecondary) AccentSkyBlue else ActiveHighlightColor
                                    val selectedBg = if (isSecondary) AccentSkyBlue.copy(alpha = 0.12f) else ActiveItemBg
                                    val langName = if (showMediaInfo) formatLanguageName(track.language) else ""
                                    val cleanTitle = cleanTrackTitle(track.title, "Track ${idx + 1}")
                                    val displayTitle = if (langName.isNotBlank() && !cleanTitle.contains(langName, ignoreCase = true)) {
                                        "$cleanTitle • $langName"
                                    } else cleanTitle

                                    key(track.id) {
                                    SwipeableTrackItem(
                                        primaryTitle = displayTitle,
                                        badgeTag = null,
                                        metadataTags = trackMetadataTags(
                                            track = track,
                                            showMediaInfo = showMediaInfo,
                                            selectionLabel = if (isSecondary) "Secondary" else if (isPrimary) "Primary" else null
                                        ),
                                        isSelected = isSelected,
                                        isSecondary = isSecondary,
                                        isLastTouched = isLastTouched,
                                        selectedColor = selectedColor,
                                        selectedBgColor = selectedBg,
                                        selectionTag = null,
                                        translationStatus = translationStatusByTrackId[track.id] ?: TrackTranslationStatus.Idle,
                                        onCancelTranslate = if (onRemoveTrack != null) { { onRemoveTrack(track.id) } } else null,
                                        segmentPosition = segmentPositionFor(idx, importantTracks.size),
                                        onRemove = if (onRemoveTrack != null) { { onRemoveTrack(track.id) } } else null,
                                        swipeLeftToRightToRemove = true,
                                        onClick = { handleTrackToggle(track, displayTitle) }
                                    )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2.5 GENERATED SUBTITLES (on-device tinyasr tracks)
                if (generatedTracks.isNotEmpty()) {
                    if (embeddedTracks.isNotEmpty() || importantTracks.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(2.dp))
                            HorizontalDivider(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                thickness = 1.dp,
                                color = Neutral.S94A3B8.copy(alpha = 0.35f)
                            )
                        }
                    }

                    item {
                        SubtitleGeneratedSectionHeader(
                            count = generatedTracks.size,
                            isExpanded = isGeneratedExpanded,
                            onToggleExpanded = {
                                isGeneratedExpanded = !isGeneratedExpanded
                                TrackSectionExpandPrefs.setExpanded(searchPanelContext, "sub_generated", isGeneratedExpanded)
                            }
                        )
                    }

                    item {
                        SubtitleGeneratedSectionList(
                            tracks = generatedTracks,
                            isExpanded = isGeneratedExpanded,
                            showMediaInfo = showMediaInfo,
                            lastTouchedTrackId = lastTouchedTrackId,
                            generationStatusByTrackId = generationStatusByTrackId,
                            isPrimaryTrack = isPrimaryTrack,
                            isSecondaryTrack = isSecondaryTrack,
                            onCancelGenerate = onCancelGenerate,
                            onRemoveTrack = onRemoveTrack,
                            onTrackClick = handleTrackToggle
                        )
                    }
                }

                // 3. UPLOADED SUBTITLES
                if (uploadedTracks.isNotEmpty()) {
                    if (embeddedTracks.isNotEmpty() || importantTracks.isNotEmpty() || generatedTracks.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(2.dp))
                            HorizontalDivider(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                thickness = 1.dp,
                                color = Neutral.S94A3B8.copy(alpha = 0.35f)
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    isUploadedExpanded = !isUploadedExpanded
                                    TrackSectionExpandPrefs.setExpanded(searchPanelContext, "sub_uploaded", isUploadedExpanded)
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StyledIcon(
                                    imageVector = Icons.Outlined.FolderOpen,
                                    contentDescription = null,
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Uploaded Subtitles (${uploadedTracks.size})",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NormalItemColor
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "External",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SecondaryTextColor
                                )
                                val arrowRotation by animateFloatAsState(
                                    targetValue = if (isUploadedExpanded) 180f else 0f,
                                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                                    label = "uploadedArrowRotation"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            isUploadedExpanded = !isUploadedExpanded
                                            TrackSectionExpandPrefs.setExpanded(searchPanelContext, "sub_uploaded", isUploadedExpanded)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    StyledIcon(
                                        drawableRes = R.drawable.viaura_list_arrow_down,
                                        contentDescription = if (isUploadedExpanded) "Collapse uploaded subtitles" else "Expand uploaded subtitles",
                                        tint = SecondaryTextColor,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .graphicsLayer { rotationZ = arrowRotation }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        AnimatedVisibility(
                            visible = isUploadedExpanded,
                            enter = fadeIn(animationSpec = tween(220)) +
                                    expandVertically(
                                        expandFrom = Alignment.Top,
                                        animationSpec = tween(260, easing = FastOutSlowInEasing)
                                    ),
                            exit = fadeOut(animationSpec = tween(160)) +
                                   shrinkVertically(
                                       shrinkTowards = Alignment.Top,
                                       animationSpec = tween(220, easing = FastOutSlowInEasing)
                                   )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(com.example.ui.components.expressiveListSpacing(original = 4.dp))
                            ) {
                                uploadedTracks.forEachIndexed { idx, track ->
                                    val isPrimary = isPrimaryTrack(track.id)
                                    val isSecondary = isSecondaryTrack(track.id)
                                    val isSelected = isPrimary || isSecondary
                                    val isLastTouched = isSelected && (lastTouchedTrackId == track.id)
                                    val selectedColor = if (isSecondary) AccentSkyBlue else ActiveHighlightColor
                                    val selectedBg = if (isSecondary) AccentSkyBlue.copy(alpha = 0.12f) else ActiveItemBg

                                    val originalName = track.originalFilename.ifBlank { track.title }
                                    val cleanName = if (originalName.contains('.')) originalName.substringBeforeLast('.') else originalName
                                    key(track.id) {
                                    SwipeableTrackItem(
                                        primaryTitle = cleanName,
                                        badgeTag = null,
                                        metadataTags = trackMetadataTags(
                                            track = track,
                                            showMediaInfo = showMediaInfo,
                                            selectionLabel = if (isSecondary) "Secondary" else if (isPrimary) "Primary" else null
                                        ),
                                        isSelected = isSelected,
                                        isSecondary = isSecondary,
                                        isLastTouched = isLastTouched,
                                        selectedColor = selectedColor,
                                        selectedBgColor = selectedBg,
                                        selectionTag = null,
                                        translationStatus = translationStatusByTrackId[track.id] ?: TrackTranslationStatus.Idle,
                                        segmentPosition = segmentPositionFor(idx, uploadedTracks.size),
                                        onRemove = if (onRemoveTrack != null) { { onRemoveTrack(track.id) } } else null,
                                        swipeLeftToRightToRemove = true,
                                        onClick = {
                                            handleTrackToggle(track, cleanName)
                                        }
                                    )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (isSearchMode && showLanguageSheet) {
        SubtitleLanguageSheet(
            state = searchState,
            isLandscape = isLandscape,
            glassBlurTransparency = glassBlurTransparency,
            onDismiss = {
                showLanguageSheet = false
                if (searchState.langCodes != languagesBeforeSheet && searchState.query.isNotBlank()) searchNonce += 1
            }
        )
    }
}

