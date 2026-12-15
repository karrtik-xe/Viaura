#include "ass_direct.h"

#include <stdlib.h>
#include <string.h>
#include <android/log.h>
#include <ass/ass.h>

#define LOG_TAG "assrender"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

struct AssDirectContext {
    int width;
    int height;
    float font_scale;
    int dirty;
    int last_had_content;
    int cur_buf;
    int buf_min_y[2];
    int buf_max_y[2];

    int override_enabled;
    char font_name[256];
    double font_size;
    int bold;
    int italic;
    int underline;
    int alignment;
    int border_style;
    double outline;
    double shadow;
    double spacing;
    uint32_t primary_color;
    uint32_t outline_color;
    uint32_t back_color;

    ASS_Library *ass_library;
    ASS_Renderer *ass_renderer;
    ASS_Track *ass_track;
};

static void apply_style_override_internal(AssDirectContext *ctx) {
    if (!ctx || !ctx->ass_renderer) return;
    if (!ctx->override_enabled) {
        ass_set_selective_style_override_enabled(ctx->ass_renderer, ASS_OVERRIDE_DEFAULT);
        ctx->dirty = 1;
        return;
    }

    // libass scales ASS_OVERRIDE_BIT_FONT_SIZE_FIELDS / ASS_OVERRIDE_BIT_BORDER from PlayResY=288
    // to track->PlayResY, whereas Viaura's typography units target a 1080p PlayResY canvas.
    const double s = 288.0 / 1080.0;

    ASS_Style st;
    memset(&st, 0, sizeof(st));
    st.Name = "Default";
    st.FontName = ctx->font_name[0] ? ctx->font_name : "sans-serif";
    st.FontSize = (ctx->font_size > 1.0 ? ctx->font_size : 52.0) * s;
    st.PrimaryColour = ctx->primary_color;
    st.SecondaryColour = ctx->primary_color;
    st.OutlineColour = ctx->outline_color;
    st.BackColour = ctx->back_color;
    st.Bold = ctx->bold ? 1 : 0;
    st.Italic = ctx->italic ? 1 : 0;
    st.Underline = ctx->underline ? 1 : 0;
    st.StrikeOut = 0;
    st.ScaleX = 1.0;
    st.ScaleY = 1.0;
    st.Spacing = ctx->spacing * s;
    st.Angle = 0.0;
    st.BorderStyle = (ctx->border_style == 3) ? 3 : 1;
    st.Outline = (ctx->outline >= 0.0 ? ctx->outline : 0.0) * s;
    st.Shadow = (ctx->shadow >= 0.0 ? ctx->shadow : 0.0) * s;
    st.Alignment = (ctx->alignment >= 1 && ctx->alignment <= 9) ? ctx->alignment : 2;
    st.MarginL = 8;
    st.MarginR = 8;
    st.MarginV = 10;
    st.Encoding = 1;

    ass_set_selective_style_override(ctx->ass_renderer, &st);
    ass_set_selective_style_override_enabled(
        ctx->ass_renderer,
        ASS_OVERRIDE_FULL_STYLE |
        ASS_OVERRIDE_BIT_FONT_NAME |
        ASS_OVERRIDE_BIT_FONT_SIZE_FIELDS |
        ASS_OVERRIDE_BIT_COLORS |
        ASS_OVERRIDE_BIT_ATTRIBUTES |
        ASS_OVERRIDE_BIT_BORDER |
        ASS_OVERRIDE_BIT_ALIGNMENT
    );
    ctx->dirty = 1;
}

AssDirectContext *ass_direct_init(int width, int height, float font_scale) {
    AssDirectContext *ctx = calloc(1, sizeof(AssDirectContext));
    if (!ctx) return NULL;

    ctx->width = width;
    ctx->height = height;
    ctx->font_scale = font_scale;
    ctx->dirty = 1;
    ctx->last_had_content = 0;
    ctx->cur_buf = 0;
    ctx->buf_min_y[0] = height;
    ctx->buf_min_y[1] = height;
    ctx->buf_max_y[0] = 0;
    ctx->buf_max_y[1] = 0;

    ctx->ass_library = ass_library_init();
    if (!ctx->ass_library) {
        LOGE("Failed to init libass library");
        free(ctx);
        return NULL;
    }
    // Enable libass debug messages
    ass_set_message_cb(ctx->ass_library,
        (void (*)(int, const char *, va_list, void *))NULL, NULL);
    ass_set_extract_fonts(ctx->ass_library, 1);

    ctx->ass_renderer = ass_renderer_init(ctx->ass_library);
    if (!ctx->ass_renderer) {
        LOGE("Failed to init libass renderer");
        ass_library_done(ctx->ass_library);
        free(ctx);
        return NULL;
    }

    ass_set_storage_size(ctx->ass_renderer, width, height);
    ass_set_frame_size(ctx->ass_renderer, width, height);
    ass_set_font_scale(ctx->ass_renderer, (double)font_scale);
    ass_set_hinting(ctx->ass_renderer, ASS_HINTING_NONE);
    // Use fontconfig to discover system fonts (including CJK fallbacks)
    ass_set_fonts(ctx->ass_renderer, NULL, "sans-serif",
                  ASS_FONTPROVIDER_FONTCONFIG, NULL, 1);

    LOGI("ass_direct initialized: %dx%d, font_scale=%.2f (with system fonts)", width, height, font_scale);
    return ctx;
}

int ass_direct_load_header(AssDirectContext *ctx, const char *header_data, int header_size) {
    if (!ctx || !header_data || header_size <= 0) return -1;

    // Free previous track if any
    if (ctx->ass_track) {
        ass_free_track(ctx->ass_track);
        ctx->ass_track = NULL;
    }

    ctx->ass_track = ass_new_track(ctx->ass_library);
    if (!ctx->ass_track) {
        LOGE("Failed to create ASS track");
        return -1;
    }

    ass_process_codec_private(ctx->ass_track, (char *)header_data, header_size);
    apply_style_override_internal(ctx);
    ctx->dirty = 1;
    ctx->last_had_content = 0;

    LOGI("Loaded ASS header: %d bytes, %d styles",
         header_size, ctx->ass_track->n_styles);
    return 0;
}

void ass_direct_add_font(AssDirectContext *ctx, const char *name,
                         const char *data, int data_size) {
    if (!ctx || !data || data_size <= 0) return;
    // Only register the font data here. Rebuilding the font index (ass_set_fonts) for every attached font rescanned all
    // system fonts each time and froze playback of MKVs with dozens of fonts; the caller rebuilds it once per batch
    // through ass_direct_reload_fonts().
    ass_add_font(ctx->ass_library, name, (char *)data, data_size);
    ctx->dirty = 1;

    LOGI("Added font: %s (%d bytes)", name ? name : "unnamed", data_size);
}

void ass_direct_process_chunk(AssDirectContext *ctx, const char *data, int size,
                              int64_t start_ms, int64_t duration_ms) {
    if (!ctx || !ctx->ass_track || !data || size <= 0) return;
    ass_process_chunk(ctx->ass_track, (char *)data, size, start_ms, duration_ms);
    ctx->dirty = 1;
}

void ass_direct_process_data(AssDirectContext *ctx, const char *data, int size) {
    if (!ctx || !ctx->ass_track || !data || size <= 0) return;
    ass_process_data(ctx->ass_track, (char *)data, size);
    ctx->dirty = 1;
}

int ass_direct_render_frame(AssDirectContext *ctx, int64_t time_ms, uint8_t *out_pixels) {
    if (!ctx || !ctx->ass_track || !ctx->ass_renderer || !out_pixels)
        return 0;

    int changed = 0;
    ASS_Image *img = ass_render_frame(ctx->ass_renderer, ctx->ass_track,
                                      time_ms, &changed);

    if (changed == 0 && !ctx->dirty) {
        return 2;
    }

    int b = ctx->cur_buf & 1;
    size_t row_stride = (size_t)ctx->width * 4;

    if (!img) {
        int was_blank = !ctx->last_had_content && !ctx->dirty;
        ctx->dirty = 0;
        ctx->last_had_content = 0;
        if (was_blank) {
            return 2;
        }
        int cl_min = ctx->buf_min_y[b];
        int cl_max = ctx->buf_max_y[b];
        if (cl_min < cl_max && cl_min >= 0 && cl_max <= ctx->height) {
            memset(out_pixels + (size_t)cl_min * row_stride, 0, (size_t)(cl_max - cl_min) * row_stride);
        }
        ctx->buf_min_y[b] = ctx->height;
        ctx->buf_max_y[b] = 0;
        return 0;
    }

    // Clear only previously drawn rows on this buffer (5-10x faster for 60/120fps karaoke)
    int cl_min = ctx->buf_min_y[b];
    int cl_max = ctx->buf_max_y[b];
    if (cl_min < cl_max && cl_min >= 0 && cl_max <= ctx->height) {
        memset(out_pixels + (size_t)cl_min * row_stride, 0, (size_t)(cl_max - cl_min) * row_stride);
    }

    // Composite all ASS_Image layers into the RGBA output buffer
    int has_content = 0;
    int new_min_y = ctx->height;
    int new_max_y = 0;
    while (img) {
        if (img->w == 0 || img->h == 0) {
            img = img->next;
            continue;
        }

        has_content = 1;
        uint8_t r = (img->color >> 24) & 0xFF;
        uint8_t g = (img->color >> 16) & 0xFF;
        uint8_t b_col = (img->color >> 8) & 0xFF;
        uint8_t a = 255 - (img->color & 0xFF);

        uint8_t *src = img->bitmap;
        int y_start = img->dst_y < 0 ? -img->dst_y : 0;
        int y_end = img->h;
        if (img->dst_y + y_end > ctx->height) y_end = ctx->height - img->dst_y;
        int x_start = img->dst_x < 0 ? -img->dst_x : 0;
        int x_end = img->w;
        if (img->dst_x + x_end > ctx->width) x_end = ctx->width - img->dst_x;

        if (x_start < x_end && y_start < y_end) {
            int abs_y0 = img->dst_y + y_start;
            int abs_y1 = img->dst_y + y_end;
            if (abs_y0 < new_min_y) new_min_y = abs_y0;
            if (abs_y1 > new_max_y) new_max_y = abs_y1;
            src += y_start * img->stride;
            for (int y = y_start; y < y_end; y++) {
                uint8_t *dst = out_pixels + ((img->dst_y + y) * ctx->width + (img->dst_x + x_start)) * 4;
                for (int x = x_start; x < x_end; x++) {
                    uint8_t alpha = (uint8_t)(((uint32_t)src[x] * a + 127U) / 255U);
                    if (alpha == 0) {
                        dst += 4;
                        continue;
                    }

                    // Android ARGB_8888 requires premultiplied RGB (RGB <= A).
                    // Blending straight RGB into dst caused halo/pixel tearing on outlines & shadows.
                    uint8_t dst_a = dst[3];
                    if (dst_a == 0) {
                        dst[0] = (uint8_t)((alpha * r + 127U) / 255U);
                        dst[1] = (uint8_t)((alpha * g + 127U) / 255U);
                        dst[2] = (uint8_t)((alpha * b_col + 127U) / 255U);
                        dst[3] = alpha;
                    } else {
                        uint32_t inv = 255U - alpha;
                        dst[0] = (uint8_t)((alpha * r + inv * dst[0] + 127U) / 255U);
                        dst[1] = (uint8_t)((alpha * g + inv * dst[1] + 127U) / 255U);
                        dst[2] = (uint8_t)((alpha * b_col + inv * dst[2] + 127U) / 255U);
                        dst[3] = (uint8_t)(alpha + (inv * dst_a + 127U) / 255U);
                    }
                    dst += 4;
                }
                src += img->stride;
            }
        }
        img = img->next;
    }

    ctx->buf_min_y[b] = new_min_y;
    ctx->buf_max_y[b] = new_max_y;
    if (has_content) {
        ctx->cur_buf = 1 - b;
    }
    ctx->dirty = 0;
    ctx->last_had_content = has_content;
    return has_content;
}

int ass_direct_render(AssDirectContext *ctx, int64_t time_ms, uint8_t *out_pixels) {
    int status = ass_direct_render_frame(ctx, time_ms, out_pixels);
    if (status == 2) return ctx && ctx->last_had_content ? 1 : 0;
    return status;
}

void ass_direct_flush(AssDirectContext *ctx) {
    if (!ctx || !ctx->ass_track) return;
    ass_flush_events(ctx->ass_track);
    ctx->dirty = 1;
    ctx->last_had_content = 0;
    LOGI("Flushed ASS events");
}

int ass_direct_load_script(AssDirectContext *ctx, const char *script_data, int script_size) {
    if (!ctx || !ctx->ass_library || !script_data || script_size <= 0) return -1;
    char *copy = (char *)malloc((size_t)script_size + 1);
    if (!copy) return -1;
    memcpy(copy, script_data, (size_t)script_size);
    copy[script_size] = '\0';

    if (ctx->ass_track) {
        ass_free_track(ctx->ass_track);
        ctx->ass_track = NULL;
    }

    ctx->ass_track = ass_read_memory(ctx->ass_library, copy, (size_t)script_size, NULL);
    free(copy);

    if (!ctx->ass_track) {
        LOGE("Failed to parse ASS script from memory (%d bytes)", script_size);
        return -1;
    }
    apply_style_override_internal(ctx);
    ctx->dirty = 1;
    ctx->last_had_content = 0;
    LOGI("Loaded full ASS script: %d styles, %d events",
         ctx->ass_track->n_styles, ctx->ass_track->n_events);
    return 0;
}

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
) {
    if (!ctx) return;
    ctx->override_enabled = override_enabled ? 1 : 0;
    if (font_name && font_name[0]) {
        strncpy(ctx->font_name, font_name, sizeof(ctx->font_name) - 1);
        ctx->font_name[sizeof(ctx->font_name) - 1] = '\0';
    } else {
        ctx->font_name[0] = '\0';
    }
    ctx->font_size = font_size;
    ctx->bold = bold ? 1 : 0;
    ctx->italic = italic ? 1 : 0;
    ctx->underline = underline ? 1 : 0;
    ctx->alignment = alignment;
    ctx->border_style = border_style;
    ctx->outline = outline;
    ctx->shadow = shadow;
    ctx->spacing = spacing;
    ctx->primary_color = primary_color;
    ctx->outline_color = outline_color;
    ctx->back_color = back_color;
    apply_style_override_internal(ctx);
}

void ass_direct_set_font_scale(AssDirectContext *ctx, float font_scale) {
    if (!ctx || !ctx->ass_renderer) return;
    ctx->font_scale = font_scale;
    ass_set_font_scale(ctx->ass_renderer, (double)font_scale);
    ctx->dirty = 1;
}

void ass_direct_set_line_position(AssDirectContext *ctx, double line_position) {
    if (!ctx || !ctx->ass_renderer) return;
    ass_set_line_position(ctx->ass_renderer, line_position);
    ctx->dirty = 1;
}

void ass_direct_set_frame_size(AssDirectContext *ctx, int width, int height) {
    if (!ctx || !ctx->ass_renderer || width <= 0 || height <= 0) return;
    ctx->width = width;
    ctx->height = height;
    ass_set_storage_size(ctx->ass_renderer, width, height);
    ass_set_frame_size(ctx->ass_renderer, width, height);
    ctx->dirty = 1;
}

void ass_direct_reload_fonts(AssDirectContext *ctx) {
    if (!ctx || !ctx->ass_renderer) return;
    ass_set_fonts(ctx->ass_renderer, NULL, "sans-serif",
                  ASS_FONTPROVIDER_FONTCONFIG, NULL, 1);
    ctx->dirty = 1;
}

void ass_direct_destroy(AssDirectContext *ctx) {
    if (!ctx) return;

    if (ctx->ass_track)
        ass_free_track(ctx->ass_track);
    if (ctx->ass_renderer)
        ass_renderer_done(ctx->ass_renderer);
    if (ctx->ass_library)
        ass_library_done(ctx->ass_library);

    free(ctx);
    LOGI("ass_direct destroyed");
}
