package com.example.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Runs an agent download on screen, the way the user does it by hand: the Online Video list selects the card,
 * opens the download sheet, the sheet picks the quality and presses Download. One item at a time.
 * Used by online/ui/OnlineVideoHomePanel.kt and download/ui/OnlineDownloadOptionsSheet.kt.
 * Documented in: brain/categories/settings.md.
 */
object ViauraAgentDownloadDirector {
    data class VisibleVideo(val url: String, val title: String)
    data class Job(val id: Long, val url: String, val title: String, val maxHeight: Int, val audio: Boolean)

    private const val DEFAULT_HEIGHT = 720

    @Volatile var visible: List<VisibleVideo> = emptyList()
        private set
    private val queue = ArrayDeque<Job>()
    private var nextId = 0L
    private val _current = MutableStateFlow<Job?>(null)
    val current: StateFlow<Job?> = _current.asStateFlow()

    fun publishVisible(videos: List<VisibleVideo>) { visible = videos }

    fun findVisible(text: String): VisibleVideo? {
        val list = visible
        list.firstOrNull { it.url == text }?.let { return it }
        return list.getOrNull(ViauraAgentVoiceCommands.matchTitle(text, list.map { it.title }))
    }

    @Synchronized
    fun enqueue(video: VisibleVideo, maxHeight: Int, audio: Boolean) {
        if (_current.value?.url == video.url || queue.any { it.url == video.url }) return
        queue.addLast(Job(++nextId, video.url, video.title, if (maxHeight > 0) maxHeight else DEFAULT_HEIGHT, audio))
        if (_current.value == null) _current.value = queue.removeFirst()
    }

    @Synchronized
    fun finish(id: Long) {
        if (_current.value?.id == id) _current.value = queue.removeFirstOrNull()
    }

    /** The list left the screen: nothing can be shown any more. */
    @Synchronized
    fun cancelAll() {
        queue.clear()
        _current.value = null
        visible = emptyList()
    }
}
