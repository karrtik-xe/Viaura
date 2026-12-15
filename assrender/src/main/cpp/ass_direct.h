#ifndef ASSRENDER_ASS_DIRECT_H
#define ASSRENDER_ASS_DIRECT_H

#include <stdint.h>

typedef struct AssDirectContext AssDirectContext;

/**
 * Create a new libass-only render context (no FFmpeg).
 */
AssDirectContext *ass_direct_init(int width, int height, float font_scale);

/**
 * Load the ASS header (codec private data from ExoPlayer's Format).
 * This contains [Script Info], [V4+ Styles], etc.
 */
int ass_direct_load_header(AssDirectContext *ctx, const char *header_data, int header_size);

/**
 * Add a font attachment.
 */
void ass_direct_add_font(AssDirectContext *ctx, const char *name,
                         const char *data, int data_size);

/**
 * Process a subtitle chunk (dialogue line from ExoPlayer).
 * @param data    The raw ASS dialogue text.
 * @param size    Size of data.
 * @param start_ms Start time in milliseconds.
 * @param duration_ms Duration in milliseconds.
 */
void ass_direct_process_chunk(AssDirectContext *ctx, const char *data, int size,
                              int64_t start_ms, int64_t duration_ms);

/**
 * Render the subtitle frame at the given timestamp.
 * @param out_pixels Output buffer (RGBA, width*height*4 bytes).
 * @return 2 if unchanged since last render, 1 if content was rendered, 0 if cleared to blank.
 */
int ass_direct_render_frame(AssDirectContext *ctx, int64_t time_ms, uint8_t *out_pixels);

/**
 * Legacy wrapper returning 1 if content rendered, 0 otherwise.
 */
int ass_direct_render(AssDirectContext *ctx, int64_t time_ms, uint8_t *out_pixels);

/**
 * Process raw ASS data (full dialogue lines with embedded timing).
 */
void ass_direct_process_data(AssDirectContext *ctx, const char *data, int size);

/**
 * Flush all events (e.g. on seek or track change).
 */
void ass_direct_flush(AssDirectContext *ctx);

/**
 * Load a full ASS/SSA script from memory (headers + styles + dialogue lines).
 */
int ass_direct_load_script(AssDirectContext *ctx, const char *script_data, int script_size);

/**
 * Update the font scale multiplier at runtime.
 */
void ass_direct_set_font_scale(AssDirectContext *ctx, float font_scale);

/**
 * Update vertical line position (0 = bottom, 100 = top).
 */
void ass_direct_set_line_position(AssDirectContext *ctx, double line_position);

/**
 * Update output frame dimensions at runtime.
 */
void ass_direct_set_frame_size(AssDirectContext *ctx, int width, int height);

/**
 * Reload fontconfig & libass fonts after external/Google/fallback fonts are installed.
 */
void ass_direct_reload_fonts(AssDirectContext *ctx);

/**
 * Configure libass selective style override cleanly in memory without reloading the script.
 * Colors must be in libass 0xRRGGBBTT format (T: 0=opaque, 255=transparent).
 */
void ass_direct_set_style_override(
    AssDirectContext *ctx,
    int override_enabled,
    const char *font_name,
    double font_size,
    int bold,
    int italic,
    int underline,
    int alignment,
    int border_style,
    double outline,
    double shadow,
    double spacing,
    uint32_t primary_color,
    uint32_t outline_color,
    uint32_t back_color
);

/**
 * Destroy and free all resources.
 */
void ass_direct_destroy(AssDirectContext *ctx);

#endif // ASSRENDER_ASS_DIRECT_H
