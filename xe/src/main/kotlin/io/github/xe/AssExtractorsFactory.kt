package io.github.xe

import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor

/**
 * An [ExtractorsFactory] that:
 * 1. Sets [AssSubtitleParserFactory] so ExoPlayer doesn't crash on ASS tracks
 * 2. Replaces MatroskaExtractor with [AssMatroskaExtractor] to eavesdrop
 *    on raw ASS data for libass rendering
 * 3. Wraps it in [ResilientMatroskaExtractor] so corrupted parts of a file are jumped over automatically
 */
@UnstableApi
class AssExtractorsFactory(
    private val handler: AssHandler,
    private val disableSeekForCues: Boolean = false
) : ExtractorsFactory {

    private val defaultFactory = DefaultExtractorsFactory()
        .setSubtitleParserFactory(AssSubtitleParserFactory())

    override fun createExtractors(): Array<Extractor> {
        val defaults = defaultFactory.createExtractors()

        return defaults.map { extractor ->
            if (extractor is MatroskaExtractor && extractor !is AssMatroskaExtractor) {
                // Damaged clusters / unreadable sectors are skipped inside the extractor (no player error, no restart)
                ResilientMatroskaExtractor(AssMatroskaExtractor(handler, disableSeekForCues)) { startMs, endMs ->
                    handler.damagedRangeListener?.invoke(startMs, endMs)
                }
            } else {
                extractor
            }
        }.toTypedArray()
    }
}
