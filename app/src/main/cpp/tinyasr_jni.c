#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <android/log.h>

#include "tinyasr.h"
#include "tinylid.h"

#define LOG_TAG "TinyAsrJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE];
    int n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (!f) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    if (n == 0 || max <= 0) return 0;
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    // A single "prime" core would leave recognition on one thread: add the next-fastest cluster.
    if (big < 2) {
        CPU_ZERO(&set);
        big = 0;
        for (int i = 0; i < n; i++) {
            if (cap[i] * 10 >= max * 6) {
                CPU_SET(i, &set);
                big++;
            }
        }
    }
    if (big > 0) {
        sched_setaffinity(0, sizeof(set), &set);
    }
    return big;
}

static void throw_runtime(JNIEnv *env, const char *msg) {
    jclass cls = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (cls) {
        (*env)->ThrowNew(env, cls, msg ? msg : "tinyasr error");
    }
}

static uint8_t *read_entire_file(const char *path, size_t *out_len) {
    *out_len = 0;
    if (!path) return NULL;
    FILE *f = fopen(path, "rb");
    if (!f) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) { fclose(f); return NULL; }
    long sz = ftell(f);
    if (sz <= 0) { fclose(f); return NULL; }
    if (fseek(f, 0, SEEK_SET) != 0) { fclose(f); return NULL; }
    uint8_t *buf = (uint8_t *)malloc((size_t)sz);
    if (!buf) { fclose(f); return NULL; }
    size_t got = fread(buf, 1, (size_t)sz, f);
    fclose(f);
    if (got != (size_t)sz) { free(buf); return NULL; }
    *out_len = got;
    return buf;
}

typedef struct {
    char *data;
    size_t len;
    size_t cap;
    int count;
} JsonArrBuf;

static int json_buf_append_array(JsonArrBuf *buf, const char *arr_json) {
    if (!arr_json) return 1;
    size_t slen = strlen(arr_json);
    while (slen > 0 && (arr_json[slen - 1] == ' ' || arr_json[slen - 1] == '\n' || arr_json[slen - 1] == '\r')) slen--;
    const char *start = arr_json;
    while (slen > 0 && (*start == ' ' || *start == '\n' || *start == '\r')) { start++; slen--; }
    if (slen < 2 || start[0] != '[' || start[slen - 1] != ']') return 1;
    start++;
    slen -= 2;
    while (slen > 0 && (*start == ' ' || *start == '\n' || *start == '\r')) { start++; slen--; }
    while (slen > 0 && (start[slen - 1] == ' ' || start[slen - 1] == '\n' || start[slen - 1] == '\r')) slen--;
    if (slen == 0) return 1;

    size_t need = buf->len + slen + 4;
    if (need > buf->cap) {
        size_t ncap = buf->cap == 0 ? 4096 : buf->cap;
        while (ncap < need) ncap *= 2;
        char *nd = (char *)realloc(buf->data, ncap);
        if (!nd) return 0;
        buf->data = nd;
        buf->cap = ncap;
    }
    if (buf->len == 0) {
        buf->data[buf->len++] = '[';
    } else if (buf->count > 0) {
        buf->data[buf->len++] = ',';
    }
    memcpy(buf->data + buf->len, start, slen);
    buf->len += slen;
    buf->count++;
    return 1;
}

static jstring drain_file_chunks(JNIEnv *env, tinyasr_file *f) {
    JsonArrBuf buf = {0};
    const char *chunk;
    while ((chunk = tinyasr_file_next(f)) != NULL) {
        if (!json_buf_append_array(&buf, chunk)) {
            free(buf.data);
            return NULL;
        }
    }
    if (buf.len == 0 || buf.count == 0) {
        free(buf.data);
        return NULL;
    }
    if (buf.len + 2 > buf.cap) {
        char *nd = (char *)realloc(buf.data, buf.len + 2);
        if (!nd) { free(buf.data); return NULL; }
        buf.data = nd;
    }
    buf.data[buf.len++] = ']';
    buf.data[buf.len] = '\0';
    jstring res = (*env)->NewStringUTF(env, buf.data);
    free(buf.data);
    return res;
}

JNIEXPORT jint JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeVersion(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    return (jint)tinyasr_version();
}

JNIEXPORT jlong JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeLoad(
        JNIEnv *env, jclass clazz, jstring asrPath, jstring vadPath, jstring paraPath) {
    (void)clazz;
    if (!asrPath || !vadPath) {
        throw_runtime(env, "ASR or VAD model path is null");
        return 0;
    }
    const char *asr = (*env)->GetStringUTFChars(env, asrPath, NULL);
    const char *vad = (*env)->GetStringUTFChars(env, vadPath, NULL);
    const char *para = paraPath ? (*env)->GetStringUTFChars(env, paraPath, NULL) : NULL;

    char err[512] = {0};
    tinyasr_models *m = tinyasr_load_file(asr, vad, err, sizeof(err));
    if (!m) {
        LOGE("tinyasr_load_file failed: %s", err);
        (*env)->ReleaseStringUTFChars(env, asrPath, asr);
        (*env)->ReleaseStringUTFChars(env, vadPath, vad);
        if (paraPath && para) (*env)->ReleaseStringUTFChars(env, paraPath, para);
        throw_runtime(env, err[0] ? err : "Failed to load tinyasr model");
        return 0;
    }
    if (para && para[0] != '\0') {
        char perr[256] = {0};
        if (!tinyasr_set_para_file(m, para, perr, sizeof(perr))) {
            LOGE("tinyasr_set_para_file warning: %s", perr);
        }
    }
    int big = pin_to_big_cores();
    uint32_t threads = big > 0 ? (uint32_t)big : 2;
    if (threads > 4) threads = 4;
    tinyasr_set_threads(m, threads);
    LOGI("Loaded tinyasr model (v%u, threads=%u, big_cores=%d)", tinyasr_version(), threads, big);

    (*env)->ReleaseStringUTFChars(env, asrPath, asr);
    (*env)->ReleaseStringUTFChars(env, vadPath, vad);
    if (paraPath && para) (*env)->ReleaseStringUTFChars(env, paraPath, para);
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeFree(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env; (void)clazz;
    if (handle != 0) {
        tinyasr_free((tinyasr_models *)(intptr_t)handle);
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeModelLangs(JNIEnv *env, jclass clazz, jlong handle) {
    (void)clazz;
    jclass strCls = (*env)->FindClass(env, "java/lang/String");
    if (handle == 0) return (*env)->NewObjectArray(env, 0, strCls, NULL);
    tinyasr_models *m = (tinyasr_models *)(intptr_t)handle;
    uint32_t count = tinyasr_lang_count(m);
    jobjectArray arr = (*env)->NewObjectArray(env, (jsize)count, strCls, NULL);
    for (uint32_t i = 0; i < count; i++) {
        const char *l = tinyasr_lang(m, i);
        jstring s = (*env)->NewStringUTF(env, l ? l : "");
        (*env)->SetObjectArrayElement(env, arr, (jsize)i, s);
        (*env)->DeleteLocalRef(env, s);
    }
    return arr;
}

JNIEXPORT jlong JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeFileNew(
        JNIEnv *env, jclass clazz, jlong modelHandle, jstring langJ, jint beam, jstring contextTitleJ, jstring contextNamesJ) {
    (void)clazz;
    if (modelHandle == 0 || !langJ) {
        throw_runtime(env, "Model handle or language is null");
        return 0;
    }
    tinyasr_models *m = (tinyasr_models *)(intptr_t)modelHandle;
    const char *lang = (*env)->GetStringUTFChars(env, langJ, NULL);
    char err[512] = {0};
    pin_to_big_cores();
    tinyasr_file *f = tinyasr_file_new(m, lang, beam > 0 ? (uint32_t)beam : 4u, err, sizeof(err));
    (*env)->ReleaseStringUTFChars(env, langJ, lang);
    if (!f) {
        LOGE("tinyasr_file_new failed: %s", err);
        throw_runtime(env, err[0] ? err : "Failed to create tinyasr transcription session");
        return 0;
    }
    const char *title = contextTitleJ ? (*env)->GetStringUTFChars(env, contextTitleJ, NULL) : NULL;
    const char *names = contextNamesJ ? (*env)->GetStringUTFChars(env, contextNamesJ, NULL) : NULL;
    int hasTitle = title && title[0] != '\0';
    int hasNames = names && names[0] != '\0';
    if (hasTitle || hasNames) {
        // Character names in description get stronger context biasing so rare names aren't dropped.
        float score = hasNames ? 2.0f : 1.5f;
        tinyasr_file_set_context(f, hasTitle ? title : NULL, hasNames ? names : NULL, NULL, score);
    }
    if (contextTitleJ && title) (*env)->ReleaseStringUTFChars(env, contextTitleJ, title);
    if (contextNamesJ && names) (*env)->ReleaseStringUTFChars(env, contextNamesJ, names);
    return (jlong)(intptr_t)f;
}

JNIEXPORT jstring JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeFilePush(
        JNIEnv *env, jclass clazz, jlong fileHandle, jfloatArray pcmArr, jint offset, jint length) {
    (void)clazz;
    if (fileHandle == 0 || !pcmArr || length <= 0 || offset < 0) return NULL;
    jsize total = (*env)->GetArrayLength(env, pcmArr);
    if (offset + length > total) return NULL;
    jfloat *ptr = (*env)->GetFloatArrayElements(env, pcmArr, NULL);
    if (!ptr) return NULL;
    tinyasr_file *f = (tinyasr_file *)(intptr_t)fileHandle;
    tinyasr_file_push(f, (const float *)(ptr + offset), (size_t)length);
    (*env)->ReleaseFloatArrayElements(env, pcmArr, ptr, JNI_ABORT);
    return drain_file_chunks(env, f);
}

JNIEXPORT jstring JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeFileFinish(
        JNIEnv *env, jclass clazz, jlong fileHandle) {
    (void)clazz;
    if (fileHandle == 0) return NULL;
    tinyasr_file *f = (tinyasr_file *)(intptr_t)fileHandle;
    tinyasr_file_finish(f);
    return drain_file_chunks(env, f);
}

JNIEXPORT jfloat JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeFileProgress(
        JNIEnv *env, jclass clazz, jlong fileHandle) {
    (void)env; (void)clazz;
    if (fileHandle == 0) return -1.0f;
    return tinyasr_file_progress((const tinyasr_file *)(intptr_t)fileHandle);
}

JNIEXPORT void JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeFileFree(
        JNIEnv *env, jclass clazz, jlong fileHandle) {
    (void)env; (void)clazz;
    if (fileHandle != 0) {
        tinyasr_file_free((tinyasr_file *)(intptr_t)fileHandle);
    }
}

JNIEXPORT jlong JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeLidLoad(
        JNIEnv *env, jclass clazz, jstring lidPathJ, jstring vadPathJ) {
    (void)clazz;
    if (!lidPathJ) return 0;
    const char *lidPath = (*env)->GetStringUTFChars(env, lidPathJ, NULL);
    size_t lidLen = 0;
    uint8_t *lidBytes = read_entire_file(lidPath, &lidLen);
    (*env)->ReleaseStringUTFChars(env, lidPathJ, lidPath);
    if (!lidBytes) {
        LOGE("Failed to read tinylid model file");
        return 0;
    }
    TinylidModel *m = tinylid_load(lidBytes, lidLen);
    free(lidBytes);
    if (!m) {
        LOGE("tinylid_load failed");
        return 0;
    }
    if (vadPathJ) {
        const char *vadPath = (*env)->GetStringUTFChars(env, vadPathJ, NULL);
        size_t vadLen = 0;
        uint8_t *vadBytes = read_entire_file(vadPath, &vadLen);
        (*env)->ReleaseStringUTFChars(env, vadPathJ, vadPath);
        if (vadBytes) {
            tinylid_set_vad(m, vadBytes, vadLen);
            free(vadBytes);
        }
    }
    int big = pin_to_big_cores();
    uint32_t threads = big > 0 ? (uint32_t)big : 2;
    if (threads > 4) threads = 4;
    tinylid_set_threads(m, threads);
    return (jlong)(intptr_t)m;
}

JNIEXPORT jstring JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeLidDetect(
        JNIEnv *env, jclass clazz, jlong lidHandle, jfloatArray pcmArr, jstring candidatesJ) {
    (void)clazz;
    if (lidHandle == 0 || !pcmArr) return NULL;
    jsize len = (*env)->GetArrayLength(env, pcmArr);
    if (len <= 0) return NULL;
    jfloat *ptr = (*env)->GetFloatArrayElements(env, pcmArr, NULL);
    if (!ptr) return NULL;
    const char *candidates = candidatesJ ? (*env)->GetStringUTFChars(env, candidatesJ, NULL) : NULL;
    char langOut[32] = {0};
    float prob = 0.0f;
    pin_to_big_cores();
    int32_t rc = tinylid_detect(
            (const TinylidModel *)(intptr_t)lidHandle,
            (const float *)ptr,
            (size_t)len,
            candidates,
            langOut,
            sizeof(langOut),
            &prob
    );
    (*env)->ReleaseFloatArrayElements(env, pcmArr, ptr, JNI_ABORT);
    if (candidatesJ && candidates) (*env)->ReleaseStringUTFChars(env, candidatesJ, candidates);
    if (rc != 1 || langOut[0] == '\0') return NULL;
    char out[64];
    snprintf(out, sizeof(out), "%s|%.4f", langOut, prob);
    return (*env)->NewStringUTF(env, out);
}

JNIEXPORT void JNICALL
Java_com_example_subtitles_generate_TinyAsrNative_nativeLidFree(
        JNIEnv *env, jclass clazz, jlong lidHandle) {
    (void)env; (void)clazz;
    if (lidHandle != 0) {
        tinylid_free((TinylidModel *)(intptr_t)lidHandle);
    }
}
