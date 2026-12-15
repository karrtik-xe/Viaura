package com.example.ui.components

import com.example.ui.theme.Neutral

import com.example.ui.theme.AccentContainerLight
import com.example.ui.theme.AccentSkyBlueStrong
import com.example.ui.theme.isAppInDarkTheme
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
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.Environment
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale


/**
 * On-device subtitle scanner and combined Device + Online subtitle search UI extracted from [SubtitleSelectionPanel].
 * Feature: Subtitle selection & search panel (`SubtitleSelectionPanel`).
 * Entry point: `subtitles/panels/SubtitleSelectionPanel.kt`.
 * Documented in: `brain/categories/subtitles.md`.
 */
/**
 * Helper to clean video title into searchable keyword query
 */
fun cleanVideoTitleForSearch(title: String): String {
    if (title.isBlank()) return ""
    var clean = title.substringBeforeLast('.')
    clean = clean.replace(Regex("(?i)\\b(1080p|720p|480p|4k|2160p|bluray|bdrip|webrip|web-dl|x264|x265|hevc|aac|dts)\\b"), "")
    clean = clean.replace(Regex("[\\[\\]()_.-]"), " ")
    return clean.trim().replace(Regex("\\s+"), " ")
}

/**
 * Searches local device storage folders for matching subtitle files
 */
suspend fun searchLocalDeviceSubtitles(
    query: String,
    videoTitle: String,
    season: Int? = null,
    episode: Int? = null,
    languages: List<OnlineSubLanguage> = emptyList()
): List<File> = withContext(Dispatchers.IO) {
    data class ScoredFile(val file: File, val score: Int)

    val visited = mutableSetOf<String>()
    val scored = mutableListOf<ScoredFile>()
    // The typed name is not a file name: do not cut it at a "." ("Dr. Stone" must stay "dr stone").
    val normalizedQuery = query.replace(Regex("[\\[\\]()_.-]"), " ").trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
    val normalizedVideo = cleanVideoTitleForSearch(videoTitle).lowercase(Locale.ROOT)

    // Search by meaningful tokens instead of requiring the complete filename to match.
    // This handles common release-name differences such as:
    //   Video: "Bleach - 110 [FHD 1080p]..."
    //   Subtitle: "Bleach_110.ass" / "110.srt" / "Bleach - 110.eng.srt"
    // Episode numbers are intentionally weighted more heavily than generic words.
    val stopWords = setOf(
        "the", "a", "an", "and", "or", "of", "to", "in", "on", "for", "with",
        "episode", "ep", "sub", "subs", "subtitle", "subtitles", "eng", "english",
        "jpn", "jap", "japanese", "multi", "dual", "audio", "video"
    )

    fun tokens(text: String): List<String> = text
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .split(Regex("\\s+"))
        .map { it.trim() }
        .filter { it.length >= 2 && it !in stopWords }
        .distinct()

    val queryTokens = tokens(if (normalizedQuery.isNotBlank()) normalizedQuery else normalizedVideo)
    val videoTokens = tokens(normalizedVideo)
    val effectiveTokens = (queryTokens + videoTokens).distinct()

    if (effectiveTokens.isEmpty()) return@withContext emptyList()

    fun baseScore(file: File): Int {
        val fileName = file.nameWithoutExtension.lowercase(Locale.ROOT)
        val folderName = file.parentFile?.name?.lowercase(Locale.ROOT).orEmpty()
        val searchable = "$fileName $folderName"
        val fileTokens = tokens(searchable)
        var score = 0
        var matched = 0

        for (token in effectiveTokens) {
            val numeric = token.all { it.isDigit() }
            val exact = fileTokens.any { it == token }
            val contains = searchable.contains(token)
            if (exact || contains) {
                matched++
                score += if (numeric) 6 else 3
                if (exact) score += 2
            }
        }

        // A complete normalized base-name match is a strong signal.
        if (fileName == normalizedQuery || fileName == normalizedVideo) score += 20
        if (normalizedVideo.isNotBlank() && fileName.contains(normalizedVideo)) score += 8

        // If an episode number exists in the query/video title, require it when possible.
        val queryNumbers = effectiveTokens.filter { it.all(Char::isDigit) && it.length >= 1 }
        if (queryNumbers.isNotEmpty()) {
            val hasEpisodeNumber = queryNumbers.any { searchable.contains(it) }
            if (!hasEpisodeNumber) return 0
        }

        // At least one meaningful token must match. For multi-token searches, reward stronger
        // overlap but don't require the subtitle filename to reproduce the entire video name.
        if (matched == 0) return 0
        val minimum = if (queryTokens.size >= 2) 5 else 3
        return if (score >= minimum) score else 0
    }

    // With an episode given (the usual case for series), only files for exactly that season / episode are kept:
    // "Show.S14E03.srt" is dropped when S14E02 is wanted. Without an episode the scoring above is used as before.
    val queryNumbers = queryTokens.mapNotNull { it.toIntOrNull() }.toSet()
    val markerLike = Regex("(?i)s\\d+e\\d+|\\d+x\\d+|\\d{1,4}")
    val nameTokens = queryTokens.filter { !it.matches(markerLike) }

    fun episodeScore(file: File): Int {
        val fileName = file.nameWithoutExtension
        val folder = file.parentFile?.name.orEmpty()
        var verdict = SubtitleEpisodeMatcher.verdict(fileName, season, episode, queryNumbers)
        if (verdict == 0) verdict = SubtitleEpisodeMatcher.verdict(folder, season, episode, queryNumbers)
        if (verdict != 1) return 0
        if (season != null) {
            val folderSeason = SubtitleEpisodeMatcher.folderSeason(folder)
            if (folderSeason != null && folderSeason != season) return 0
        }
        val searchable = "$fileName $folder".lowercase(Locale.ROOT)
        val fileTokens = tokens(searchable)
        var matched = 0
        for (token in nameTokens) if (fileTokens.contains(token) || searchable.contains(token)) matched++
        if (nameTokens.isNotEmpty()) {
            val need = maxOf(1, (nameTokens.size + 1) / 2)
            if (matched < need) return 0
        }
        var score = 22 + matched * 3
        if (fileName.lowercase(Locale.ROOT) == normalizedVideo) score += 10
        return score
    }

    // Language tag in the file name ("Show.S14E02.eng.srt"): a small boost for the chosen languages, a small
    // penalty for another language. Files without a tag stay as they are.
    fun firstWord(name: String) = name.lowercase(Locale.ROOT).substringBefore(' ')
    val selectedWords = languages.flatMap { listOf(firstWord(it.name), it.code3) }.toSet()
    val selectedShort = languages.map { it.code }.toSet()
    val allWords = OnlineSubtitleLanguages.all.flatMap { listOf(firstWord(it.name), it.code3) }.toSet()
    val allShort = OnlineSubtitleLanguages.all.map { it.code }.toSet()

    fun languageAdjust(file: File): Int {
        if (languages.isEmpty()) return 0
        val parts = file.nameWithoutExtension.lowercase(Locale.ROOT).split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return 0
        val last = parts.last()
        val hitSelected = parts.any { it in selectedWords } || last in selectedShort
        val hitOther = parts.any { it in allWords && it !in selectedWords } || (last.length == 2 && last in allShort && last !in selectedShort)
        return when {
            hitSelected -> 4
            hitOther -> -4
            else -> 0
        }
    }

    fun scoreFile(file: File): Int {
        val base = if (episode != null) episodeScore(file) else baseScore(file)
        if (base <= 0) return 0
        return (base + languageAdjust(file)).coerceAtLeast(1)
    }

    val candidateRoots = listOfNotNull(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
        File(Environment.getExternalStorageDirectory(), "Videos"),
        File(Environment.getExternalStorageDirectory(), "Subtitles"),
        File(Environment.getExternalStorageDirectory(), "Download"),
        Environment.getExternalStorageDirectory()
    )

    fun scanDir(dir: File, depth: Int) {
        if (depth > 4 || scored.size >= 120 || !dir.exists() || !dir.canRead()) return
        val canonical = try { dir.canonicalPath } catch (_: Throwable) { dir.absolutePath }
        if (!visited.add(canonical)) return

        val files = try { dir.listFiles() } catch (_: Throwable) { null } ?: return
        for (f in files) {
            if (f.isDirectory) {
                if (!f.name.startsWith(".") && !f.name.equals("Android", ignoreCase = true)) {
                    scanDir(f, depth + 1)
                }
            } else if (f.isFile && STRICT_SUBTITLE_EXTENSIONS.contains(f.extension.lowercase(Locale.ROOT))) {
                val score = scoreFile(f)
                if (score > 0) scored.add(ScoredFile(f, score))
            }
            if (scored.size >= 120) return
        }
    }

    for (root in candidateRoots) {
        if (root.exists() && root.canRead()) scanDir(root, 0)
        if (scored.size >= 120) break
    }

    scored
        .distinctBy { it.file.absolutePath }
        .sortedWith(compareByDescending<ScoredFile> { it.score }.thenBy { it.file.name.lowercase(Locale.ROOT) })
        .take(120)
        .map { it.file }
}

/**
 * 1. SUBTITLE TRACK SELECTION PANEL
 * Matches user's exact reference screenshot:
 * - Top minus drag handle centered horizontally.
 * - Header Left: Clickable "+ Add external subtitles" with Add icon.
 * - Header Right: Search icon (auto-fills search), Palette icon, Time Adjust icon.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.SubtitleSearchResultsListSection(
    searchState: SubtitleSearchState,
    foundSubtitleFiles: List<File>,
    isSearching: Boolean,
    isFilesExpanded: Boolean,
    onToggleFilesExpanded: () -> Unit,
    isOnlineExpanded: Boolean,
    onToggleOnlineExpanded: () -> Unit,
    searchScope: CoroutineScope,
    onImportSubtitle: () -> Unit,
    onSelectSubtitleFile: ((File) -> Unit)?,
    onShowNotification: (String) -> Unit,
    onDismissRequest: () -> Unit,
) {
// SEARCH RESULTS VIEW: "Matching Subtitle Files" (device) and "Online Subtitles" - both expand / collapse the same way
val deduplicatedSubtitleFiles = remember(foundSubtitleFiles) {
    val seen = HashSet<String>()
    foundSubtitleFiles.filter { file -> seen.add(file.absolutePath) }
}
val sectionEnter = fadeIn(animationSpec = tween(240)) +
    slideInVertically(
        initialOffsetY = { fullHeight -> fullHeight / 3 },
        animationSpec = tween(300, easing = FastOutSlowInEasing)
    ) +
    expandVertically(
        expandFrom = Alignment.Top,
        animationSpec = tween(300, easing = FastOutSlowInEasing)
    )
val sectionExit = fadeOut(animationSpec = tween(180)) +
    slideOutVertically(
        targetOffsetY = { fullHeight -> -fullHeight / 4 },
        animationSpec = tween(240, easing = FastOutSlowInEasing)
    ) +
    shrinkVertically(
        shrinkTowards = Alignment.Top,
        animationSpec = tween(240, easing = FastOutSlowInEasing)
    )

LazyColumn(
    modifier = Modifier
        .weight(1f, fill = false)
        .fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
    contentPadding = PaddingValues(vertical = 2.dp)
) {
    // ---- Device section
    item(key = "device_header") {
        SubtitleSearchSectionHeader(
            title = if (isSearching) "Matching Subtitle Files" else "Matching Subtitle Files (${deduplicatedSubtitleFiles.size})",
            trailingLabel = "Device",
            expanded = isFilesExpanded,
            loading = isSearching,
            onToggle = { onToggleFilesExpanded() }
        )
    }
    item(key = "device_content") {
        AnimatedVisibility(visible = isFilesExpanded, enter = sectionEnter, exit = sectionExit) {
            if (isSearching) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = ActiveHighlightColor
                    )
                }
            } else if (deduplicatedSubtitleFiles.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    StyledIcon(
                        imageVector = Icons.Outlined.Subtitles,
                        contentDescription = null,
                        tint = Neutral.S94A3B8,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (searchState.query.isBlank()) "No subtitle files found on device" else "No subtitle files found for \"${searchState.query}\"",
                        color = SecondaryTextColor,
                        fontSize = 13.5.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(sheetWhite(AccentContainerLight))
                            .clickable {
                                onImportSubtitle()
                                onDismissRequest()
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Browse in Full File Explorer",
                            color = AccentSkyBlueStrong,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    deduplicatedSubtitleFiles.forEach { file ->
                        val ext = file.extension.uppercase(Locale.ROOT)
                        val folderPath = file.parentFile?.absolutePath ?: file.parent ?: ""
                        val displayFolderPath = if (folderPath.startsWith("/storage/emulated/0")) {
                            folderPath.removePrefix("/storage/emulated/0")
                        } else folderPath

                        val isDark = com.example.ui.theme.isAppInDarkTheme()
                        val fileItemBg = if (isDark) Neutral.D1E293B.copy(alpha = 0.50f) else sheetWhite(Neutral.F8FAFC)
                        val fileItemBorder = if (isDark) Color.White.copy(alpha = 0.18f) else Neutral.E2E8F0
                        val iconBadgeBg = if (isDark) AccentSkyBlueStrong.copy(alpha = 0.25f) else sheetWhite(AccentContainerLight)
                        val iconBadgeTint = if (isDark) AccentSkyBlue else AccentSkyBlueStrong

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(fileItemBg)
                                .border(1.dp, fileItemBorder, RoundedCornerShape(12.dp))
                                .cardBounceClick {
                                    onSelectSubtitleFile?.invoke(file)
                                    onShowNotification("Loaded: ${file.name}")
                                    onDismissRequest()
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(iconBadgeBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    StyledIcon(
                                        imageVector = Icons.Outlined.Subtitles,
                                        contentDescription = null,
                                        tint = iconBadgeTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = file.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = NormalItemColor,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.weight(1f, fill = false).basicMarquee(iterations = Int.MAX_VALUE)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(iconBadgeBg)
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = ext,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = iconBadgeTint
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))

                                    Text(
                                        text = "📁 $displayFolderPath",
                                        fontSize = 11.sp,
                                        color = SecondaryTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Online section (same look; collapsed until expanded)
    item(key = "online_header") {
        SubtitleSearchSectionHeader(
            title = if (searchState.running) "Online Subtitles" else "Online Subtitles (${searchState.results.size})",
            trailingLabel = "Online",
            expanded = isOnlineExpanded,
            loading = searchState.running,
            onToggle = { onToggleOnlineExpanded() }
        )
    }
    item(key = "online_content") {
        AnimatedVisibility(visible = isOnlineExpanded, enter = sectionEnter, exit = sectionExit) {
            OnlineSubtitleSectionContent(
                state = searchState,
                scope = searchScope,
                onSubtitleFile = { file -> onSelectSubtitleFile?.invoke(file) },
                onNotify = onShowNotification,
                onDone = onDismissRequest
            )
        }
    }
}
}

/** Collapsible section header of the search screen: [icon] Title (count) ........ Device / Online [arrow]. */
@Composable
internal fun SubtitleSearchSectionHeader(
    title: String,
    trailingLabel: String,
    expanded: Boolean,
    loading: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onToggle() }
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
                text = title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = NormalItemColor
            )
            if (loading) {
                Spacer(modifier = Modifier.width(8.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = ActiveHighlightColor
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = trailingLabel,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = SecondaryTextColor
            )
            val arrowRotation by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                label = "searchSectionArrowRotation"
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { onToggle() },
                contentAlignment = Alignment.Center
            ) {
                StyledIcon(
                    drawableRes = R.drawable.viaura_list_arrow_down,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = SecondaryTextColor,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = arrowRotation }
                )
            }
        }
    }
}
