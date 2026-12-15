package com.example.player

/**
 * Data models for ExoPlayer audio/subtitle tracks, online audio sources, live DVR seek ranges,
 * and video chapters.
 * Feature: Media3 ExoPlayer Engine. Entry point: ViauraPlayerController (player/xe/XePlayerEngineController.kt).
 * Documented in: brain/categories/player-xe-engine.md.
 */

data class PlayerMediaTrack(
    val id: Int,
    val type: String, // "audio" or "sub"
    val title: String,
    val language: String,
    val codec: String,
    val isSelected: Boolean,
    val isExternal: Boolean = false,
    val originalFilename: String = "",
    val isSecondarySelected: Boolean = false,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isHearingImpaired: Boolean = false,
    val isVisualImpaired: Boolean = false,
    val isAudioCommentary: Boolean = false
)

/** One audio stream (original / dubbed / auto-translated) of an online video, attached to ExoPlayer. */
data class OnlineAudioSource(val url: String, val title: String, val language: String)

/** Seekable part of a live stream (DVR / time-shift window) in the same timeline as the playback position. */
data class LiveSeekRange(val startMs: Long, val endMs: Long)

data class PlayerVideoChapter(
    val index: Int,
    val title: String,
    val timeMs: Long,
    val formattedTime: String
)
