#!/usr/bin/env bash
set -euo pipefail

# Builds stripped assrender prebuilt shared libraries (.so) and headers for x86 and x86_64
# using Android NDK r27c, producing unversioned Android SONAMEs matching arm64-v8a/armeabi-v7a.

REPO_ROOT="$(pwd)"
NDK="${ANDROID_NDK_HOME:-${ANDROID_HOME:-}/ndk/27.3.13750724}"
if [ ! -d "$NDK" ]; then
  echo "Android NDK not found at $NDK" >&2
  exit 1
fi

TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
SYSROOT="$TOOLCHAIN/sysroot"
API=21
JOBS="$(nproc || echo 4)"

sudo apt-get update -qq
sudo apt-get install -y -qq autoconf automake libtool pkg-config gperf patchelf cmake ninja-build curl xz-utils bzip2 >/dev/null

SRC_DIR="/tmp/assrender-x86-src"
rm -rf "$SRC_DIR"
mkdir -p "$SRC_DIR"

fetch_extract() {
  local name="$1" url="$2" dest="$3"
  local arc="$SRC_DIR/$name"
  echo ">>> Fetching $name"
  curl -fL --retry 5 --retry-delay 3 -o "$arc" "$url"
  mkdir -p "$dest"
  case "$arc" in
    *.tar.gz|*.tgz) tar -xzf "$arc" -C "$dest" --strip-components=1 ;;
    *.tar.xz)       tar -xJf "$arc" -C "$dest" --strip-components=1 ;;
    *.tar.bz2)      tar -xjf "$arc" -C "$dest" --strip-components=1 ;;
    *) echo "Unknown archive format: $arc" >&2; exit 1 ;;
  esac
}

fetch_extract "expat-2.6.4.tar.gz" "https://github.com/libexpat/libexpat/releases/download/R_2_6_4/expat-2.6.4.tar.gz" "$SRC_DIR/expat"
fetch_extract "fribidi-1.0.16.tar.xz" "https://github.com/fribidi/fribidi/releases/download/v1.0.16/fribidi-1.0.16.tar.xz" "$SRC_DIR/fribidi"
fetch_extract "freetype-2.13.3.tar.xz" "https://download.savannah.gnu.org/releases/freetype/freetype-2.13.3.tar.xz" "$SRC_DIR/freetype"
fetch_extract "harfbuzz-10.1.0.tar.xz" "https://github.com/harfbuzz/harfbuzz/releases/download/10.1.0/harfbuzz-10.1.0.tar.xz" "$SRC_DIR/harfbuzz"
fetch_extract "fontconfig-2.15.0.tar.xz" "https://www.freedesktop.org/software/fontconfig/release/fontconfig-2.15.0.tar.xz" "$SRC_DIR/fontconfig"
fetch_extract "libass-0.17.3.tar.gz" "https://github.com/libass/libass/releases/download/0.17.3/libass-0.17.3.tar.gz" "$SRC_DIR/libass"
fetch_extract "mbedtls-3.6.2.tar.bz2" "https://github.com/Mbed-TLS/mbedtls/releases/download/mbedtls-3.6.2/mbedtls-3.6.2.tar.bz2" "$SRC_DIR/mbedtls"
fetch_extract "ffmpeg-7.1.1.tar.xz" "https://ffmpeg.org/releases/ffmpeg-7.1.1.tar.xz" "$SRC_DIR/ffmpeg"

# Ensure autotools config.sub recognizes android cleanly if needed
build_abi() {
  local ABI="$1" TRIPLE="$2" FF_ARCH="$3" FF_CPU="$4"
  echo "=========================================="
  echo "Building assrender prebuilts for $ABI ($TRIPLE)"
  echo "=========================================="

  local PREFIX="/tmp/assrender-prebuilt-$ABI"
  local MBEDTLS_PREFIX="/tmp/mbedtls-install-$ABI"
  local BUILD_DIR="/tmp/assrender-work-$ABI"
  rm -rf "$PREFIX" "$MBEDTLS_PREFIX" "$BUILD_DIR"
  mkdir -p "$PREFIX" "$MBEDTLS_PREFIX" "$BUILD_DIR"

  local CC="$TOOLCHAIN/bin/${TRIPLE}${API}-clang"
  local CXX="$TOOLCHAIN/bin/${TRIPLE}${API}-clang++"
  local AR="$TOOLCHAIN/bin/llvm-ar"
  local RANLIB="$TOOLCHAIN/bin/llvm-ranlib"
  local STRIP="$TOOLCHAIN/bin/llvm-strip"
  local LD="$TOOLCHAIN/bin/ld"

  local COMMON_CFLAGS="-fPIC -Os"
  local COMMON_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,--gc-sections"

  # 1. expat
  cmake -S "$SRC_DIR/expat" -B "$BUILD_DIR/expat" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
    -DCMAKE_INSTALL_PREFIX="$PREFIX" -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_SHARED_LIBS=ON -DEXPAT_BUILD_TOOLS=OFF -DEXPAT_BUILD_EXAMPLES=OFF -DEXPAT_BUILD_TESTS=OFF \
    -DCMAKE_SHARED_LINKER_FLAGS="$COMMON_LDFLAGS"
  cmake --build "$BUILD_DIR/expat" -j"$JOBS"
  cmake --install "$BUILD_DIR/expat"
  mkdir -p "$PREFIX/lib/pkgconfig"
  if [ ! -f "$PREFIX/lib/pkgconfig/expat.pc" ]; then
    cat > "$PREFIX/lib/pkgconfig/expat.pc" <<EOF
prefix=$PREFIX
exec_prefix=\${prefix}
libdir=\${exec_prefix}/lib
includedir=\${prefix}/include

Name: expat
Description: expat XML parser
Version: 2.6.4
Libs: -L\${libdir} -lexpat
Cflags: -I\${includedir}
EOF
  fi

  # 2. fribidi
  mkdir -p "$BUILD_DIR/fribidi"
  pushd "$BUILD_DIR/fribidi" >/dev/null
  CC="$CC" CXX="$CXX" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" \
    CFLAGS="$COMMON_CFLAGS" LDFLAGS="$COMMON_LDFLAGS" \
    "$SRC_DIR/fribidi/configure" --host="$TRIPLE" --prefix="$PREFIX" --enable-shared --disable-static --disable-docs
  make -j"$JOBS"
  make install
  popd >/dev/null

  # 3. freetype
  cmake -S "$SRC_DIR/freetype" -B "$BUILD_DIR/freetype" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
    -DCMAKE_INSTALL_PREFIX="$PREFIX" -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_SHARED_LIBS=ON -DFT_DISABLE_HARFBUZZ=TRUE -DFT_DISABLE_BZIP2=TRUE -DFT_DISABLE_PNG=TRUE -DFT_DISABLE_BROTLI=TRUE \
    -DCMAKE_SHARED_LINKER_FLAGS="$COMMON_LDFLAGS"
  cmake --build "$BUILD_DIR/freetype" -j"$JOBS"
  cmake --install "$BUILD_DIR/freetype"
  # freetype2.pc declares Requires.private: zlib, which isn't inside $PREFIX/lib/pkgconfig
  if [ ! -f "$PREFIX/lib/pkgconfig/zlib.pc" ]; then
    cat > "$PREFIX/lib/pkgconfig/zlib.pc" <<EOF
prefix=$SYSROOT/usr
exec_prefix=\${prefix}
libdir=\${exec_prefix}/lib
includedir=\${prefix}/include

Name: zlib
Description: zlib compression library (Android NDK)
Version: 1.3.1
Libs: -lz
Cflags:
EOF
  fi

  # 4. harfbuzz
  cmake -S "$SRC_DIR/harfbuzz" -B "$BUILD_DIR/harfbuzz" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
    -DCMAKE_INSTALL_PREFIX="$PREFIX" -DCMAKE_PREFIX_PATH="$PREFIX" -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_SHARED_LIBS=ON -DHB_HAVE_FREETYPE=ON -DHB_HAVE_FONTCONFIG=OFF -DHB_BUILD_TESTS=OFF -DHB_BUILD_UTILS=OFF \
    -DFREETYPE_INCLUDE_DIRS="$PREFIX/include/freetype2" -DFREETYPE_LIBRARY="$PREFIX/lib/libfreetype.so" \
    -DCMAKE_SHARED_LINKER_FLAGS="$COMMON_LDFLAGS"
  cmake --build "$BUILD_DIR/harfbuzz" -j"$JOBS"
  cmake --install "$BUILD_DIR/harfbuzz"
  if [ ! -f "$PREFIX/lib/pkgconfig/harfbuzz.pc" ]; then
    cat > "$PREFIX/lib/pkgconfig/harfbuzz.pc" <<EOF
prefix=$PREFIX
exec_prefix=\${prefix}
libdir=\${exec_prefix}/lib
includedir=\${prefix}/include

Name: harfbuzz
Description: HarfBuzz text shaping library
Version: 10.1.0
Requires.private: freetype2
Libs: -L\${libdir} -lharfbuzz
Cflags: -I\${includedir}/harfbuzz
EOF
  fi

  # 5. fontconfig
  mkdir -p "$BUILD_DIR/fontconfig"
  pushd "$BUILD_DIR/fontconfig" >/dev/null
  CC="$CC" CXX="$CXX" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" \
    PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig" \
    CFLAGS="$COMMON_CFLAGS -I$PREFIX/include -I$PREFIX/include/freetype2" \
    LDFLAGS="$COMMON_LDFLAGS -L$PREFIX/lib" \
    FREETYPE_CFLAGS="-I$PREFIX/include/freetype2" FREETYPE_LIBS="-L$PREFIX/lib -lfreetype" \
    EXPAT_CFLAGS="-I$PREFIX/include" EXPAT_LIBS="-L$PREFIX/lib -lexpat" \
    "$SRC_DIR/fontconfig/configure" --host="$TRIPLE" --prefix="$PREFIX" \
    --enable-shared --disable-static --disable-docs --disable-nls --enable-libxml2=no \
    --with-default-fonts=/system/fonts
  make -j"$JOBS"
  make install
  popd >/dev/null

  # 6. libass
  mkdir -p "$BUILD_DIR/libass"
  pushd "$BUILD_DIR/libass" >/dev/null
  CC="$CC" CXX="$CXX" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" \
    PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig" \
    CFLAGS="$COMMON_CFLAGS -I$PREFIX/include -I$PREFIX/include/freetype2" \
    LDFLAGS="$COMMON_LDFLAGS -L$PREFIX/lib" \
    FRIBIDI_CFLAGS="-I$PREFIX/include/fribidi" FRIBIDI_LIBS="-L$PREFIX/lib -lfribidi" \
    FREETYPE_CFLAGS="-I$PREFIX/include/freetype2" FREETYPE_LIBS="-L$PREFIX/lib -lfreetype -lz" \
    HARFBUZZ_CFLAGS="-I$PREFIX/include/harfbuzz" HARFBUZZ_LIBS="-L$PREFIX/lib -lharfbuzz" \
    FONTCONFIG_CFLAGS="-I$PREFIX/include" FONTCONFIG_LIBS="-L$PREFIX/lib -lfontconfig" \
    "$SRC_DIR/libass/configure" --host="$TRIPLE" --prefix="$PREFIX" \
    --enable-shared --disable-static --disable-asm --disable-require-system-font-provider --enable-fontconfig
  make -j"$JOBS"
  make install
  popd >/dev/null

  # 7. mbedtls (static)
  cmake -S "$SRC_DIR/mbedtls" -B "$BUILD_DIR/mbedtls" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$API" \
    -DCMAKE_INSTALL_PREFIX="$MBEDTLS_PREFIX" -DCMAKE_BUILD_TYPE=Release \
    -DENABLE_PROGRAMS=OFF -DENABLE_TESTING=OFF -DUSE_SHARED_MBEDTLS_LIBRARY=OFF -DUSE_STATIC_MBEDTLS_LIBRARY=ON \
    -DCMAKE_C_FLAGS="$COMMON_CFLAGS"
  cmake --build "$BUILD_DIR/mbedtls" -j"$JOBS"
  cmake --install "$BUILD_DIR/mbedtls"

  # 8. FFmpeg (stripped subtitle-only build matching arm64-v8a/armeabi-v7a)
  mkdir -p "$BUILD_DIR/ffmpeg"
  pushd "$BUILD_DIR/ffmpeg" >/dev/null
  "$SRC_DIR/ffmpeg/configure" \
    --prefix="$PREFIX" \
    --enable-cross-compile \
    --target-os=android \
    --arch="$FF_ARCH" \
    --cpu="$FF_CPU" \
    --cc="$CC" \
    --cxx="$CXX" \
    --ar="$AR" \
    --ranlib="$RANLIB" \
    --strip="$STRIP" \
    --sysroot="$SYSROOT" \
    --enable-version3 \
    --enable-shared \
    --disable-static \
    --disable-programs \
    --disable-doc \
    --disable-htmlpages \
    --disable-manpages \
    --disable-podpages \
    --disable-txtpages \
    --disable-everything \
    --enable-demuxer=matroska \
    --enable-demuxer=mov \
    --enable-demuxer=avi \
    --enable-demuxer=mpegts \
    --enable-demuxer=srt \
    --enable-demuxer=ass \
    --enable-decoder=ass \
    --enable-decoder=ssa \
    --enable-decoder=srt \
    --enable-decoder=subrip \
    --enable-decoder=pgssub \
    --enable-decoder=dvdsub \
    --enable-decoder=dvbsub \
    --enable-parser=matroska \
    --enable-protocol=file \
    --enable-protocol=http \
    --enable-protocol=https \
    --enable-protocol=tcp \
    --enable-protocol=tls \
    --enable-protocol=httpproxy \
    --enable-protocol=hls \
    --enable-network \
    --enable-mbedtls \
    --disable-avdevice \
    --disable-swscale \
    --disable-postproc \
    --disable-avfilter \
    --disable-encoders \
    --disable-muxers \
    --disable-bsfs \
    --disable-filters \
    --disable-indevs \
    --disable-outdevs \
    --disable-vulkan \
    --disable-vdpau \
    --disable-vaapi \
    --disable-videotoolbox \
    --disable-audiotoolbox \
    --disable-asm \
    --extra-cflags="$COMMON_CFLAGS -I$MBEDTLS_PREFIX/include" \
    --extra-ldflags="$COMMON_LDFLAGS -L$MBEDTLS_PREFIX/lib" \
    --extra-libs="-lmbedtls -lmbedx509 -lmbedcrypto"

  # Force unversioned SONAMEs for Android
  sed -i -E 's/^SLIBNAME_WITH_MAJOR=.*/SLIBNAME_WITH_MAJOR=$(SLIBNAME)/' ffbuild/config.mak
  sed -i -E 's/^SLIBNAME_WITH_VERSION=.*/SLIBNAME_WITH_VERSION=$(SLIBNAME)/' ffbuild/config.mak
  sed -i -E 's/^SLIB_INSTALL_NAME=.*/SLIB_INSTALL_NAME=$(SLIBNAME)/' ffbuild/config.mak
  sed -i -E 's/^SLIB_INSTALL_LINKS=.*/SLIB_INSTALL_LINKS=/' ffbuild/config.mak
  make -j"$JOBS"
  make install
  popd >/dev/null

  # 9. Stage into assrender/src/main/jniLibs/$ABI and assrender/prebuilt/$ABI/include
  local JNI_OUT="$REPO_ROOT/assrender/src/main/jniLibs/$ABI"
  local INC_OUT="$REPO_ROOT/assrender/prebuilt/$ABI/include"
  rm -rf "$JNI_OUT" "$INC_OUT"
  mkdir -p "$JNI_OUT" "$INC_OUT"
  cp -a "$PREFIX/include/." "$INC_OUT/"

  local LIBS=(ass avcodec avformat avutil swresample expat fontconfig freetype fribidi harfbuzz)
  for name in "${LIBS[@]}"; do
    local src_so="$PREFIX/lib/lib${name}.so"
    if [ ! -e "$src_so" ]; then
      echo "Missing $src_so" >&2
      exit 1
    fi
    cp -L "$src_so" "$JNI_OUT/lib${name}.so"
  done

  # Normalize SONAME and NEEDED entries to unversioned lib*.so + strip symbols
  for name in "${LIBS[@]}"; do
    local target="$JNI_OUT/lib${name}.so"
    patchelf --set-soname "lib${name}.so" "$target"
    while IFS= read -r needed; do
      case "$needed" in
        *.so.*)
          local base="${needed%%.so.*}.so"
          patchelf --replace-needed "$needed" "$base" "$target"
          ;;
      esac
    done < <(patchelf --print-needed "$target")
    "$STRIP" --strip-unneeded "$target"
    if readelf -d "$target" | grep -E "SONAME|NEEDED" | grep -q "\.so\."; then
      echo "ERROR: versioned .so. entry remains in $target:" >&2
      readelf -d "$target" | grep -E "SONAME|NEEDED" >&2
      exit 1
    fi
  done

  echo ">>> Built $ABI:"
  ls -lh "$JNI_OUT"
}

build_abi "x86" "i686-linux-android" "x86" "i686"
build_abi "x86_64" "x86_64-linux-android" "x86_64" "x86-64"
