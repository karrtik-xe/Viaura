cmake_minimum_required(VERSION 3.22.1)
project(assrender C)

set(PREBUILT_INC_DIR "${CMAKE_SOURCE_DIR}/../../../prebuilt/${ANDROID_ABI}/include")
set(PREBUILT_LIB_DIR "${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")

# --- FFmpeg libraries ---
add_library(avformat SHARED IMPORTED)
set_target_properties(avformat PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libavformat.so"
)

add_library(avcodec SHARED IMPORTED)
set_target_properties(avcodec PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libavcodec.so"
)

add_library(avutil SHARED IMPORTED)
set_target_properties(avutil PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libavutil.so"
)

add_library(swresample SHARED IMPORTED)
set_target_properties(swresample PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libswresample.so"
)

# --- libass and dependencies ---
add_library(ass SHARED IMPORTED)
set_target_properties(ass PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libass.so"
)

add_library(freetype SHARED IMPORTED)
set_target_properties(freetype PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libfreetype.so"
)

add_library(fribidi SHARED IMPORTED)
set_target_properties(fribidi PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libfribidi.so"
)

add_library(harfbuzz SHARED IMPORTED)
set_target_properties(harfbuzz PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libharfbuzz.so"
)

add_library(fontconfig SHARED IMPORTED)
set_target_properties(fontconfig PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libfontconfig.so"
)

add_library(expat SHARED IMPORTED)
set_target_properties(expat PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_LIB_DIR}/libexpat.so"
)

# --- Include paths ---
include_directories(
    "${PREBUILT_INC_DIR}"
)

# --- Our library ---
add_library(assrender SHARED
    assrender_jni.c
    subtitle_pipeline.c
    ass_direct.c
    ass_direct_jni.c
)

target_link_options(assrender PRIVATE "-Wl,-z,max-page-size=16384")

target_link_libraries(assrender
    avformat
    avcodec
    avutil
    swresample
    ass
    freetype
    fribidi
    harfbuzz
    fontconfig
    expat
    android
    jnigraphics
    log
)
