package com.example.ui.components

import android.content.Context

/*
 * Saved manga reader settings and reading progress.
 * Feature: Manga reader. Entry point: MangaChapterReader.kt.
 * Documented in: brain/categories/providers-and-cloudstream.md.
 */

internal enum class MangaDirection { LTR, RTL, VERTICAL }
internal enum class MangaProgressBar { LEFT, TOP, BOTTOM, RIGHT, NONE }
internal enum class MangaBackground { BLACK, GREY, WHITE, AMBIENCE }

internal data class MangaReaderSettings(
    val direction: MangaDirection = MangaDirection.VERTICAL,
    val doublePage: Boolean = false,
    val slideEffect: Boolean = true,
    val autoAdvanceSec: Int = 8,
    val stripMargin: Int = 0,
    val autoScrollStep: Boolean = false,
    val autoScrollSpeed: Int = 140,
    val progressBar: MangaProgressBar = MangaProgressBar.LEFT,
    val preloadAll: Boolean = false,
    val hideOnDoubleTap: Boolean = false,
    val greyscale: Boolean = false,
    val landscapeSpread: Boolean = true,
    val keepScreenOn: Boolean = true,
    val volumeKeys: Boolean = false,
    val background: MangaBackground = MangaBackground.BLACK,
    /** -1 = follow the phone, else 0.02..1 */
    val brightness: Float = -1f,
    /** Saved normalized position (0..1) of the draggable Translate button; -1 = default below 3-dot button. */
    val translateBtnX: Float = -1f,
    val translateBtnY: Float = -1f
)

private const val SETTINGS_PREFS = "viaura_manga_reader"
private const val PROGRESS_PREFS = "viaura_manga_progress"

private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: fallback

internal fun loadMangaSettings(context: Context): MangaReaderSettings {
    val p = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
    val d = MangaReaderSettings()
    return runCatching {
        MangaReaderSettings(
            direction = enumOr(p.getString("direction", null), d.direction),
            doublePage = p.getBoolean("double", d.doublePage),
            slideEffect = p.getBoolean("slide", d.slideEffect),
            autoAdvanceSec = p.getInt("advance", d.autoAdvanceSec),
            stripMargin = p.getInt("margin", d.stripMargin),
            autoScrollStep = p.getBoolean("step", d.autoScrollStep),
            autoScrollSpeed = p.getInt("speed", d.autoScrollSpeed),
            progressBar = enumOr(p.getString("progress", null), d.progressBar),
            preloadAll = p.getBoolean("preload_all", d.preloadAll),
            hideOnDoubleTap = p.getBoolean("double_tap", d.hideOnDoubleTap),
            greyscale = p.getBoolean("grey", d.greyscale),
            landscapeSpread = p.getBoolean("land_spread", d.landscapeSpread),
            keepScreenOn = p.getBoolean("keep_on", d.keepScreenOn),
            volumeKeys = p.getBoolean("volume", d.volumeKeys),
            background = enumOr(p.getString("background", null), d.background),
            brightness = p.getFloat("brightness", d.brightness),
            translateBtnX = p.getFloat("translate_btn_x", d.translateBtnX),
            translateBtnY = p.getFloat("translate_btn_y", d.translateBtnY)
        )
    }.getOrDefault(d)
}

internal fun saveMangaSettings(context: Context, s: MangaReaderSettings) {
    context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE).edit()
        .putString("direction", s.direction.name)
        .putBoolean("double", s.doublePage)
        .putBoolean("slide", s.slideEffect)
        .putInt("advance", s.autoAdvanceSec)
        .putInt("margin", s.stripMargin)
        .putBoolean("step", s.autoScrollStep)
        .putInt("speed", s.autoScrollSpeed)
        .putString("progress", s.progressBar.name)
        .putBoolean("preload_all", s.preloadAll)
        .putBoolean("double_tap", s.hideOnDoubleTap)
        .putBoolean("grey", s.greyscale)
        .putBoolean("land_spread", s.landscapeSpread)
        .putBoolean("keep_on", s.keepScreenOn)
        .putBoolean("volume", s.volumeKeys)
        .putString("background", s.background.name)
        .putFloat("brightness", s.brightness)
        .putFloat("translate_btn_x", s.translateBtnX)
        .putFloat("translate_btn_y", s.translateBtnY)
        .apply()
}

internal fun saveMangaProgress(context: Context, title: String, chapterIndex: Int, pageNumber: Int, totalPages: Int) {
    runCatching {
        val key = title.lowercase().trim()
        context.getSharedPreferences(PROGRESS_PREFS, Context.MODE_PRIVATE).edit()
            .putInt("page_$key", pageNumber)
            .putInt("total_$key", totalPages)
            .putInt("ch_idx_$key", chapterIndex)
            .putLong("time_$key", System.currentTimeMillis())
            .apply()
    }
}

internal data class MangaChapterProgress(
    val page: Int,
    val total: Int,
    val lastReadAt: Long
)

internal fun loadMangaChapterProgress(context: Context, title: String): MangaChapterProgress? =
    runCatching {
        val key = title.lowercase().trim()
        val p = context.getSharedPreferences(PROGRESS_PREFS, Context.MODE_PRIVATE)
        val total = p.getInt("total_$key", 0)
        val page = p.getInt("page_$key", 0)
        val time = p.getLong("time_$key", 0L)
        if (total <= 0 || page <= 0 || time <= 0L) null
        else MangaChapterProgress(page.coerceIn(1, total), total, time)
    }.getOrNull()

internal fun loadSavedMangaPage(context: Context, title: String, maxPages: Int): Int =
    runCatching {
        val key = title.lowercase().trim()
        context.getSharedPreferences(PROGRESS_PREFS, Context.MODE_PRIVATE)
            .getInt("page_$key", 1)
            .coerceIn(1, maxPages.coerceAtLeast(1))
    }.getOrDefault(1)

/** Providers often list the newest chapter first; then "next chapter" is the previous list index. */
internal fun mangaChaptersDescending(titles: List<String>): Boolean {
    fun number(t: String): Float? =
        (Regex("""ch(?:apter)?\.?\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)
            ?: Regex("""\d+(?:\.\d+)?""").findAll(t).lastOrNull()?.value)?.toFloatOrNull()
    if (titles.size < 2) return false
    val first = number(titles.first()) ?: return false
    val last = number(titles.last()) ?: return false
    return first > last
}
