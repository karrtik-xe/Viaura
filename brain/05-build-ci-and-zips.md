# 05 — Build, CI & Zips

All APKs are built by `.github/workflows/build-apk.yml` (job `Build & Package APKs` on `ubuntu-24.04` with JDK 17).

## CI Execution Order (`.github/workflows/build-apk.yml`)
1. **Checkout repository** (`fetch-depth: 20`).
2. **Remove legacy file paths**: Reads `.github/legacy-paths.txt` and deletes stale files left over from reorganizations before compilation.
3. **Unpack packed source folders**: Clears and unzips `lyrics-providers-src.zip`, `widgets-src.zip`, and `unit-tests-src.zip` into `app/src/`.
4. **Unpack vector icons**: Unzips `viaura-icons.zip` into `app/src/main/res/`.
5. **Compute app version**: Sets `VIAURA_BUILD_NUMBER` (`github.run_number`), `VIAURA_VERSION_NAME` (tag on release, `<latest>beta<run>` on push/dispatch), and `VIAURA_ARTIFACT_PREFIX`.
6. **Fetch CI-only external assets (not committed per Rule R5)**:
   - `app/src/main/assets/fonts/GoNotoCurrent-Regular.ttf`
   - `app/src/ytdlp/assets/ytdl/python313.zip` & `yt-dlp`
   - `app/src/main/assets/anime4k/Anime4K_*.glsl` (non-fatal)
   - `app/src/main/cpp/third_party/quickjs/` (QuickJS-NG `v0.16.2` C sources for `libqjs.so`)
   - `app/src/ytdlp/assets/cacert.pem` & `app/src/ytdlp/jniLibs/<abi>/libpython.so` (from `mpvRx` APK)
7. **Prepare `:cloudstream-lib`**: Unzips `app/src/packed/cloudstream-lib.zip` into `app/src/cloudstream-lib/` if `build.gradle.kts` is missing.
8. **Toolchain & checks**: JDK 17, Android SDK (API 36, NDK `27.3.13750724`, CMake `3.22.1`), duplicate resource checks.
9. **Gradle build**: Prepares keystore (`KEYSTORE_PATH` secret or `.github/signing/debug.keystore.b64`), runs `./gradlew :app:assembleRelease` (produces `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`, and universal APKs).
10. **Artifacts & GitHub Release**: Uploads APKs, generates `z-viaura-build-<N>.txt` summary asset, and publishes/updates GitHub Release (keeping latest 5 nightlies).

## Zip → Target Folder Mapping
All zips are also unpacked automatically by `settings.gradle.kts` for local/Android Studio builds when target folders do not exist yet. All unpacked targets are git-ignored in `.gitignore`.

| Zip File (current path) | Unpacks Into (`-d` target) | Resulting Target Path | Contents |
|---|---|---|---|
| `app/src/packed/cloudstream-lib.zip` | `app/src/` | `app/src/cloudstream-lib/` | Gradle module `:cloudstream-lib` (163 files: `build.gradle.kts`, manifest, `com.lagradost.*`) |
| `app/src/packed/lyrics-providers-src.zip` | `app/src/` | `app/src/main/java/com/example/lyrics/providers/` | 23 Kotlin lyrics provider files (`com.example.data.lyrics.providers`) |
| `app/src/packed/widgets-src.zip` | `app/src/` | `app/src/main/java/com/example/widgets/` | 16 Kotlin reusable Compose widget files (`com.example.ui.components`) |
| `app/src/packed/unit-tests-src.zip` | `app/src/` | `app/src/test/java/` | 12 JVM unit test files (`com.example.*`) |
| `app/src/packed/viaura-icons.zip` | `app/src/main/res/` | `app/src/main/res/drawable/viaura_*.xml` | 165 `viaura_*.xml` vector drawable icons |

## How to Edit a Zipped Folder and Re-Zip Safely
1. **Unpack into the exact target**:
   - For source zips (`cloudstream-lib`, `lyrics-providers-src`, `widgets-src`, `unit-tests-src`):
     `unzip -q -o app/src/packed/<name>.zip -d app/src`
   - For icons:
     `unzip -q -o app/src/packed/viaura-icons.zip -d app/src/main/res`
2. **Edit files** (for `cloudstream-lib`, NEVER rename files or change `package` lines — Rule R4).
3. **Re-zip preserving exact relative entry paths**:
   - Source zips:
     - `cd app/src && zip -X -r packed/cloudstream-lib.zip cloudstream-lib`
     - `cd app/src && zip -X -r packed/lyrics-providers-src.zip main/java/com/example/lyrics/providers`
     - `cd app/src && zip -X -r packed/widgets-src.zip main/java/com/example/widgets`
     - `cd app/src && zip -X -r packed/unit-tests-src.zip test/java`
   - Icons:
     - `cd app/src/main/res && zip -X ../../packed/viaura-icons.zip drawable/viaura_*.xml`
4. **Update `brain/07-zip-contents.md`** and run `python3 brain/tools/check_structure.py` to confirm zip entry integrity.
