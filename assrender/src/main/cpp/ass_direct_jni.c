#include <jni.h>
#include <stdio.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <string.h>

#include "ass_direct.h"

#define LOG_TAG "assrender_jni"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

JNIEXPORT jlong JNICALL
Java_io_github_assrender_AssDirectBridge_nativeInit(
        JNIEnv *env, jobject thiz,
        jint width, jint height, jfloat font_scale) {
    (void)env; (void)thiz;
    AssDirectContext *ctx = ass_direct_init(width, height, font_scale);
    return (jlong)(intptr_t)ctx;
}

JNIEXPORT jint JNICALL
Java_io_github_assrender_AssDirectBridge_nativeLoadHeader(
        JNIEnv *env, jobject thiz,
        jlong handle, jbyteArray header_data) {
    (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    if (!ctx || !header_data) return -1;

    jsize size = (*env)->GetArrayLength(env, header_data);
    jbyte *data = (*env)->GetByteArrayElements(env, header_data, NULL);
    if (!data) return -1;

    int result = ass_direct_load_header(ctx, (const char *)data, size);
    (*env)->ReleaseByteArrayElements(env, header_data, data, JNI_ABORT);
    return result;
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeAddFont(
        JNIEnv *env, jobject thiz,
        jlong handle, jstring name, jbyteArray font_data) {
    (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    if (!ctx || !font_data) return;

    const char *cname = name ? (*env)->GetStringUTFChars(env, name, NULL) : NULL;
    jsize size = (*env)->GetArrayLength(env, font_data);
    jbyte *data = (*env)->GetByteArrayElements(env, font_data, NULL);
    if (!data) {
        if (cname) (*env)->ReleaseStringUTFChars(env, name, cname);
        return;
    }

    ass_direct_add_font(ctx, cname, (const char *)data, size);

    (*env)->ReleaseByteArrayElements(env, font_data, data, JNI_ABORT);
    if (cname) (*env)->ReleaseStringUTFChars(env, name, cname);
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeProcessChunk(
        JNIEnv *env, jobject thiz,
        jlong handle, jbyteArray data, jlong start_ms, jlong duration_ms) {
    (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    if (!ctx || !data) return;

    jsize size = (*env)->GetArrayLength(env, data);
    jbyte *bytes = (*env)->GetByteArrayElements(env, data, NULL);
    if (!bytes) return;

    ass_direct_process_chunk(ctx, (const char *)bytes, size, start_ms, duration_ms);
    (*env)->ReleaseByteArrayElements(env, data, bytes, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeProcessData(
        JNIEnv *env, jobject thiz,
        jlong handle, jbyteArray data) {
    (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    if (!ctx || !data) return;

    jsize size = (*env)->GetArrayLength(env, data);
    jbyte *bytes = (*env)->GetByteArrayElements(env, data, NULL);
    if (!bytes) return;

    ass_direct_process_data(ctx, (const char *)bytes, size);
    (*env)->ReleaseByteArrayElements(env, data, bytes, JNI_ABORT);
}

JNIEXPORT jint JNICALL
Java_io_github_assrender_AssDirectBridge_nativeRenderFrame(
        JNIEnv *env, jobject thiz,
        jlong handle, jlong time_ms, jobject bitmap) {
    (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    if (!ctx || !bitmap) return 0;

    void *pixels = NULL;
    int ret = AndroidBitmap_lockPixels(env, bitmap, &pixels);
    if (ret != ANDROID_BITMAP_RESULT_SUCCESS) {
        LOGE("Failed to lock bitmap pixels: %d", ret);
        return 0;
    }

    int status = ass_direct_render_frame(ctx, time_ms, (uint8_t *)pixels);

    AndroidBitmap_unlockPixels(env, bitmap);
    return status;
}

JNIEXPORT jboolean JNICALL
Java_io_github_assrender_AssDirectBridge_nativeRender(
        JNIEnv *env, jobject thiz,
        jlong handle, jlong time_ms, jobject bitmap) {
    (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    if (!ctx || !bitmap) return JNI_FALSE;

    void *pixels = NULL;
    int ret = AndroidBitmap_lockPixels(env, bitmap, &pixels);
    if (ret != ANDROID_BITMAP_RESULT_SUCCESS) {
        LOGE("Failed to lock bitmap pixels: %d", ret);
        return JNI_FALSE;
    }

    int has_content = ass_direct_render(ctx, time_ms, (uint8_t *)pixels);

    AndroidBitmap_unlockPixels(env, bitmap);
    return has_content ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeFlush(
        JNIEnv *env, jobject thiz, jlong handle) {
    (void)env; (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    ass_direct_flush(ctx);
}

JNIEXPORT jint JNICALL
Java_io_github_assrender_AssDirectBridge_nativeLoadScript(
        JNIEnv *env, jobject thiz,
        jlong handle, jbyteArray script_data) {
    (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    if (!ctx || !script_data) return -1;

    jsize size = (*env)->GetArrayLength(env, script_data);
    jbyte *data = (*env)->GetByteArrayElements(env, script_data, NULL);
    if (!data) return -1;

    int result = ass_direct_load_script(ctx, (const char *)data, size);
    (*env)->ReleaseByteArrayElements(env, script_data, data, JNI_ABORT);
    return result;
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeSetFontScale(
        JNIEnv *env, jobject thiz,
        jlong handle, jfloat font_scale) {
    (void)env; (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    ass_direct_set_font_scale(ctx, font_scale);
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeSetLinePosition(
        JNIEnv *env, jobject thiz,
        jlong handle, jdouble line_position) {
    (void)env; (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    ass_direct_set_line_position(ctx, line_position);
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeSetFrameSize(
        JNIEnv *env, jobject thiz,
        jlong handle, jint width, jint height) {
    (void)env; (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    ass_direct_set_frame_size(ctx, width, height);
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeSetStyleOverride(
        JNIEnv *env, jobject thiz,
        jlong handle,
        jboolean override_enabled,
        jstring font_name,
        jfloat font_size,
        jboolean bold,
        jboolean italic,
        jboolean underline,
        jint alignment,
        jint border_style,
        jfloat outline,
        jfloat shadow,
        jfloat spacing,
        jint primary_color,
        jint outline_color,
        jint back_color) {
    (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    if (!ctx) return;
    const char *cname = font_name ? (*env)->GetStringUTFChars(env, font_name, NULL) : NULL;
    ass_direct_set_style_override(
        ctx,
        override_enabled ? 1 : 0,
        cname,
        (double)font_size,
        bold ? 1 : 0,
        italic ? 1 : 0,
        underline ? 1 : 0,
        alignment,
        border_style,
        (double)outline,
        (double)shadow,
        (double)spacing,
        (uint32_t)primary_color,
        (uint32_t)outline_color,
        (uint32_t)back_color
    );
    if (cname) (*env)->ReleaseStringUTFChars(env, font_name, cname);
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeReloadFonts(
        JNIEnv *env, jobject thiz, jlong handle) {
    (void)env; (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    ass_direct_reload_fonts(ctx);
}

JNIEXPORT void JNICALL
Java_io_github_assrender_AssDirectBridge_nativeDestroy(
        JNIEnv *env, jobject thiz, jlong handle) {
    (void)env; (void)thiz;
    AssDirectContext *ctx = (AssDirectContext *)(intptr_t)handle;
    ass_direct_destroy(ctx);
}
