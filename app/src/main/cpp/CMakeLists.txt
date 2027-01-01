# Ported from xe (AGPL-3.0-or-later), adapted for Viaura.
cmake_minimum_required(VERSION 3.22.1)

project("viaura_native" C CXX)

# Release-only native optimization shared by Viaura-owned JNI/helper targets.
# Keep this scoped to our small native targets; the prebuilt xe libs AARs are
# optimized separately when their xe/FFmpeg toolchain is built.
set(VIAURA_NATIVE_RELEASE_COMPILE_OPTIONS
    "$<$<CONFIG:Release>:-ffunction-sections>"
    "$<$<CONFIG:Release>:-fdata-sections>"
    "$<$<CONFIG:Release>:-fvisibility=hidden>"
)

set(VIAURA_NATIVE_LINK_OPTIONS
    "-Wl,-z,max-page-size=16384"
    "$<$<CONFIG:Release>:-Wl,-O1>"
    "$<$<CONFIG:Release>:-Wl,--gc-sections>"
    "$<$<CONFIG:Release>:-Wl,--icf=safe>"
)

function(viaura_optimize_native_target target)
    target_compile_options(${target} PRIVATE ${VIAURA_NATIVE_RELEASE_COMPILE_OPTIONS})
    target_link_options(${target} PRIVATE ${VIAURA_NATIVE_LINK_OPTIONS})
endfunction()

# Both yt-dlp targets exist only for yt-dlp. Gradle turns this off with -PenableYtdlp=false.
option(VIAURA_ENABLE_YTDLP "Build the yt-dlp helper executables" ON)
if(VIAURA_ENABLE_YTDLP)
    # YTDLP execution wrapper for SDK 29+ bypass
    add_executable(ytdl_wrapper ytdl_exec_bridge.c)
    set_target_properties(ytdl_wrapper PROPERTIES OUTPUT_NAME "ytdl")
    set_target_properties(ytdl_wrapper PROPERTIES PREFIX "lib" SUFFIX ".so")
    viaura_optimize_native_target(ytdl_wrapper)

    # QuickJS-NG CLI used by current yt-dlp releases for YouTube n/sig challenges.
    # Package it as an executable .so beside libytdl.so so Android permits subprocess execution.
    # The QuickJS-NG sources are not committed: .github/workflows/build-apk.yml downloads the pinned release into
    # third_party/quickjs before Gradle runs. Without them (a build outside CI) only libytdl.so is produced.
    set(QUICKJS_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/quickjs")
    if(EXISTS "${QUICKJS_DIR}/quickjs.c")
        add_executable(
            qjs_runtime
            "${QUICKJS_DIR}/dtoa.c"
            "${QUICKJS_DIR}/gen/repl.c"
            "${QUICKJS_DIR}/gen/standalone.c"
            "${QUICKJS_DIR}/libregexp.c"
            "${QUICKJS_DIR}/libunicode.c"
            "${QUICKJS_DIR}/qjs.c"
            "${QUICKJS_DIR}/quickjs-libc.c"
            "${QUICKJS_DIR}/quickjs.c"
        )
        set_target_properties(
            qjs_runtime
            PROPERTIES
            OUTPUT_NAME "qjs"
            PREFIX "lib"
            SUFFIX ".so"
            C_STANDARD 11
            C_STANDARD_REQUIRED ON
            C_EXTENSIONS ON
            ENABLE_EXPORTS TRUE
        )
        target_include_directories(qjs_runtime PRIVATE "${QUICKJS_DIR}")
        target_compile_definitions(qjs_runtime PRIVATE _GNU_SOURCE QUICKJS_NG_BUILD)
        target_compile_options(qjs_runtime PRIVATE -funsigned-char)
        target_link_libraries(qjs_runtime dl m)
        viaura_optimize_native_target(qjs_runtime)
    else()
        message(WARNING "QuickJS-NG sources not found in ${QUICKJS_DIR}: libqjs.so is not built (CI fetches them).")
    endif()
endif()

# tinyasr on-device speech recognition JNI bridge (built from Rust libtinyasr.a fetched by CI).
set(TINYASR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/tinyasr")
set(TINYASR_LIB "${TINYASR_DIR}/${CMAKE_ANDROID_ARCH_ABI}/libtinyasr.a")
if(EXISTS "${TINYASR_LIB}" AND EXISTS "${TINYASR_DIR}/include/tinyasr.h")
    add_library(tinyasr_prebuilt STATIC IMPORTED)
    set_target_properties(tinyasr_prebuilt PROPERTIES IMPORTED_LOCATION "${TINYASR_LIB}")

    add_library(tinyasr_jni SHARED tinyasr_jni.c)
    target_include_directories(tinyasr_jni PRIVATE "${TINYASR_DIR}/include")
    target_compile_options(tinyasr_jni PRIVATE -O3 -ffunction-sections -fdata-sections)
    target_link_options(tinyasr_jni PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections")
    target_link_libraries(tinyasr_jni tinyasr_prebuilt log m dl)
else()
    message(WARNING "tinyasr prebuilt not found at ${TINYASR_LIB}: libtinyasr_jni.so is not built (CI builds it).")
endif()
