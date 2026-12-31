package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.MangaChapterAiChat
import com.example.ui.i18n.Text
import com.example.ui.theme.AccentGradient
import com.example.ui.theme.AccentSkyBlue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * Sheet opened by tapping the chapter name: chapter details, plus a chat about the chapter when an AI is connected.
 * Feature: Manga reader. Entry point: MangaChapterReader.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

/** What the provider knows about the title and its chapters. [chapterNotes] follows the chapter list order. */
data class MangaBookInfo(
    val synopsis: String = "",
    val tags: List<String> = emptyList(),
    val rating: String = "",
    val status: String = "",
    val chapterNotes: List<String> = emptyList()
)

private data class ChatLine(val fromUser: Boolean, val text: String, val failed: Boolean = false)

/** Chats live as long as the reader, so closing the sheet keeps them and a late reply still arrives. */
internal class MangaChapterChat(private val scope: CoroutineScope) {
    private val lines = mutableStateMapOf<String, List<ChatLine>>()
    private val waiting = mutableStateMapOf<String, Boolean>()

    fun messages(chapter: String): List<Pair<Boolean, String>> = lines[chapter].orEmpty().map { it.fromUser to it.text }
    fun isWaiting(chapter: String) = waiting[chapter] == true

    fun send(context: Context, chapter: String, details: String, question: String) {
        if (question.isBlank() || isWaiting(chapter)) return
        lines[chapter] = lines[chapter].orEmpty() + ChatLine(true, question.trim())
        waiting[chapter] = true
        val app = context.applicationContext
        // failed replies are not sent back to the model
        val history = lines[chapter].orEmpty().filterNot { it.failed }.map { it.fromUser to it.text }
        scope.launch {
            val answer = try {
                ChatLine(false, MangaChapterAiChat.reply(app, details, history))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChatLine(false, "⚠ " + (e.message ?: "AI error").take(300), failed = true)
            }
            lines[chapter] = lines[chapter].orEmpty() + answer
            waiting[chapter] = false
        }
    }
}

@Composable
internal fun MangaChapterInfoSheet(
    info: MangaBookInfo,
    manga: String,
    chapter: String,
    chapterIndex: Int,
    chapterNumber: Int,
    totalChapters: Int,
    page: Int,
    pageCount: Int,
    chat: MangaChapterChat,
    landscape: Boolean,
    transparency: Float,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val connected = remember { MangaChapterAiChat.isConnected(context) }
    val note = info.chapterNotes.getOrNull(chapterIndex).orEmpty()
    PlayerGlassModalSheet(
        panelKey = if (connected) "manga_chapter_chat" else "manga_chapter_info",
        title = "Chapter Info",
        isLandscape = landscape,
        heightFraction = if (connected) 0.80f else 0.55f,
        glassBlurTransparency = transparency,
        onDismissRequest = onDismiss
    ) {
        Column(Modifier.weight(1f).imePadding()) {
            val scroll = rememberScrollState()
            val messages = chat.messages(chapter)
            val waiting = chat.isWaiting(chapter)
            LaunchedEffect(messages.size, waiting) {
                if (messages.isNotEmpty()) scroll.animateScrollTo(scroll.maxValue)
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                androidx.compose.material3.Text(manga, color = NormalItemColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                androidx.compose.material3.Text(chapter, color = AccentSkyBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                DetailRow("Chapter", "$chapterNumber / $totalChapters")
                DetailRow("Page", "$page / $pageCount")
                if (info.status.isNotBlank()) DetailRow("Status", info.status)
                if (info.rating.isNotBlank()) DetailRow("Rating", "★ ${info.rating}")
                if (info.tags.isNotEmpty()) DetailRow("Genres", info.tags.take(8).joinToString(", "))
                if (note.isNotBlank()) DetailBlock("About this chapter", note)
                if (info.synopsis.isNotBlank()) DetailBlock("Story", info.synopsis)

                messages.forEach { (fromUser, text) ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start) {
                        Box(
                            Modifier.fillMaxWidth(0.86f).clip(RoundedCornerShape(14.dp))
                                .background(if (fromUser) ActiveItemBg else SheetButtonBgColor)
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            SelectionContainer {
                                androidx.compose.material3.Text(text, color = NormalItemColor, fontSize = 13.sp, lineHeight = 18.sp)
                            }
                        }
                    }
                }
                if (waiting) {
                    Text("Thinking…", color = SecondaryTextColor, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(10.dp))
            }

            if (connected) {
                var draft by remember(chapter) { mutableStateOf("") }
                fun send() {
                    if (draft.isBlank() || waiting) return
                    val details = buildString {
                        append("Title: $manga\nChapter: $chapter\nChapter $chapterNumber of $totalChapters, page $page of $pageCount")
                        if (note.isNotBlank()) append("\nChapter notes: ").append(note.take(600))
                        if (info.tags.isNotEmpty()) append("\nGenres: ").append(info.tags.take(8).joinToString(", "))
                        if (info.synopsis.isNotBlank()) append("\nStory: ").append(info.synopsis.take(1200))
                    }
                    chat.send(context, chapter, details, draft)
                    draft = ""
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(SheetButtonBgColor)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        if (draft.isEmpty()) Text("Ask about this chapter…", color = SecondaryTextColor, fontSize = 13.sp)
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            maxLines = 3,
                            textStyle = TextStyle(color = NormalItemColor, fontSize = 13.sp, fontFamily = com.example.ui.theme.LocalAppFontFamily.current),
                            cursorBrush = SolidColor(AccentSkyBlue),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { send() }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(AccentGradient).clickable(enabled = !waiting) { send() },
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Text("➤", color = Color.White, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = SecondaryTextColor, fontSize = 12.5.sp, modifier = Modifier.width(80.dp))
        androidx.compose.material3.Text(value, color = NormalItemColor, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DetailBlock(label: String, value: String) {
    Text(label, color = SecondaryTextColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
    androidx.compose.material3.Text(value, color = NormalItemColor, fontSize = 13.sp, lineHeight = 18.sp)
}
