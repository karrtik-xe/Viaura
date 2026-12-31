package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.i18n.Text
import com.example.ui.screens.GlassIconTint
import com.example.ui.screens.getEffectiveGlassBg
import com.example.ui.screens.getEffectiveGlassBorder
import com.example.ui.screens.playerGlassSurface
import com.example.ui.screens.topBarControlsFadingEdges
import com.example.ui.theme.AccentSkyBlue
import kotlin.math.roundToInt

/*
 * Manga reader top bar, bottom controls and edge progress bar, drawn with the video player's glass.
 * Feature: Manga reader. Entry point: MangaChapterReader.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

/** Same height as the video player's top bar. */
private val CONTROL = 44.dp

@Composable
private fun Modifier.mangaGlass(): Modifier =
    playerGlassSurface(getEffectiveGlassBg(), getEffectiveGlassBorder(), CircleShape)
        // a tap on the glass itself must not reach the page below and hide the controls
        .pointerInput(Unit) { detectTapGestures {} }

@Composable
private fun MangaCircle(enabled: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.size(CONTROL).mangaGlass().clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun MangaIconButton(iconRes: Int, label: String, active: Boolean = false, onClick: () -> Unit) {
    MangaCircle(onClick = onClick) {
        StyledIcon(iconRes, label, tint = if (active) AccentSkyBlue else GlassIconTint, modifier = Modifier.size(20.dp))
    }
}

/**
 * Same behaviour as the portrait video player's top bar: Back and three-dot stay fixed, the chapter pill and the
 * reader buttons share one row that slides under Back and out of the three-dot. Tapping the pill opens chapter info.
 */
@Composable
internal fun MangaTopBar(
    manga: String,
    chapter: String,
    landscape: Boolean,
    bookMode: Boolean,
    playing: Boolean,
    playLabel: String,
    onBack: () -> Unit,
    onMore: () -> Unit,
    onInfo: () -> Unit,
    onChapters: () -> Unit,
    onComments: () -> Unit,
    onBookMode: () -> Unit,
    onFullscreen: () -> Unit,
    onPlay: () -> Unit,
    onPlaySpeed: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(chapter, landscape) { scrollState.scrollTo(0) }
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(CONTROL)) {
        val gap = 8.dp
        val side = CONTROL + gap
        // portrait: the pill fills the space between the fixed buttons; landscape: the five buttons stay visible beside it
        val between = maxWidth - side * 2
        val pillWidth = if (landscape) (between - side * 5).coerceAtLeast(160.dp) else between.coerceAtLeast(120.dp)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CONTROL)
                .clipToBounds()
                .topBarControlsFadingEdges(episodePillWidth = side, fadeWidth = 36.dp, endFadeWidth = side)
        ) {
            Row(
                modifier = Modifier.height(CONTROL).horizontalScroll(scrollState).padding(horizontal = side),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                Column(
                    modifier = Modifier.width(pillWidth).height(CONTROL).mangaGlass().clickable(onClick = onInfo).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    androidx.compose.material3.Text(manga, color = GlassIconTint, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    androidx.compose.material3.Text(chapter, color = GlassIconTint.copy(alpha = 0.75f), fontSize = 10.5.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                MangaIconButton(R.drawable.viaura_list, "Chapters", onClick = onChapters)
                MangaIconButton(R.drawable.viaura_manga_comment, "Comments", onClick = onComments)
                MangaIconButton(R.drawable.viaura_book_open, "Book Mode", active = bookMode, onClick = onBookMode)
                MangaIconButton(R.drawable.viaura_fullscreen, "Fullscreen", onClick = onFullscreen)
                MangaIconButton(
                    if (playing) R.drawable.viaura_pause_solid else R.drawable.viaura_play_solid,
                    "Auto Play", active = playing, onClick = onPlay
                )
                if (playing) {
                    Row(Modifier.height(36.dp).mangaGlass(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clickable { onPlaySpeed(-1) }, contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Text("−", color = GlassIconTint, fontSize = 18.sp)
                        }
                        androidx.compose.material3.Text(playLabel, color = GlassIconTint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Box(Modifier.size(36.dp).clickable { onPlaySpeed(1) }, contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Text("+", color = GlassIconTint, fontSize = 18.sp)
                        }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.CenterStart)) {
            MangaCircle(onClick = onBack) {
                // the same back arrow as inside a home folder
                StyledIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = GlassIconTint, modifier = Modifier.size(22.dp))
            }
        }
        Box(Modifier.align(Alignment.CenterEnd)) {
            MangaCircle(onClick = onMore) {
                StyledIcon(Icons.Outlined.MoreVert, "Reader settings", tint = GlassIconTint, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Bottom: only the page seekbar and the previous / next chapter bar. */
@Composable
internal fun MangaBottomControls(
    page: Int,
    pageCount: Int,
    chapterNumber: Int,
    totalChapters: Int,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onChapters: () -> Unit,
    onSeekPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ---- page seekbar ----
        if (pageCount > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().height(CONTROL).mangaGlass().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.Text("$page", color = GlassIconTint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                ViauraSlider(
                    value = page.toFloat(),
                    onValueChange = { onSeekPage(it.roundToInt()) },
                    valueRange = 1f..pageCount.toFloat(),
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
                )
                androidx.compose.material3.Text("$pageCount", color = GlassIconTint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        // ---- chapter bar ----
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MangaCircle(enabled = hasPrev, onClick = onPrev) {
                StyledIcon(Icons.Rounded.SkipPrevious, "Prev chapter", tint = GlassIconTint.copy(alpha = if (hasPrev) 1f else 0.35f), modifier = Modifier.size(22.dp))
            }
            Box(
                modifier = Modifier.weight(1f).height(CONTROL).mangaGlass().clickable(onClick = onChapters),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Text(
                    "Ch. $chapterNumber / $totalChapters  •  $page / $pageCount",
                    color = GlassIconTint, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
            MangaCircle(enabled = hasNext, onClick = onNext) {
                StyledIcon(Icons.Rounded.SkipNext, "Next chapter", tint = GlassIconTint.copy(alpha = if (hasNext) 1f else 0.35f), modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Thin reading progress line on one screen edge; [progress] is read while drawing only. */
@Composable
internal fun MangaProgressLine(edge: MangaProgressBar, progress: () -> Float) {
    if (edge == MangaProgressBar.NONE) return
    Canvas(Modifier.fillMaxSize()) {
        val t = 3.dp.toPx()
        val p = progress().coerceIn(0f, 1f)
        val vertical = edge == MangaProgressBar.LEFT || edge == MangaProgressBar.RIGHT
        val at = when (edge) {
            MangaProgressBar.RIGHT -> Offset(size.width - t, 0f)
            MangaProgressBar.BOTTOM -> Offset(0f, size.height - t)
            else -> Offset.Zero
        }
        drawRect(Color.Gray.copy(alpha = 0.28f), at, if (vertical) Size(t, size.height) else Size(size.width, t))
        drawRect(AccentSkyBlue, at, if (vertical) Size(t, size.height * p) else Size(size.width * p, t))
    }
}
