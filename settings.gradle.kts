pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    // Required for NewPipeExtractor (online music search/streaming) — see brain.md Section 17.
    maven { url = uri("https://jitpack.io") }
  }
}

rootProject.name = "Viaura"

val iconsCheck = file("app/src/main/res/drawable/viaura_video_setting.xml")
val iconsZip = file("app/src/packed/viaura-icons.zip")
if (!iconsCheck.exists() && iconsZip.exists()) {
  java.util.zip.ZipFile(iconsZip).use { zip ->
    for (entry in zip.entries().asSequence()) {
      val target = file("app/src/main/res/${entry.name}")
      if (entry.isDirectory) {
        target.mkdirs()
      } else {
        target.parentFile?.mkdirs()
        zip.getInputStream(entry).use { input ->
          target.outputStream().use { output -> input.copyTo(output) }
        }
      }
    }
  }
}

// Packed source folders (many small files kept as one zip so the repo file list stays short). Entries are relative to app/src.
// The .github/workflows/build-apk.yml step "Unpack packed source folders" does the same in CI; this block is for local / AI Studio builds.
val packedSources = listOf(
  "app/src/packed/lyrics-providers-src.zip" to "app/src/main/java/com/example/lyrics/providers",
  "app/src/packed/widgets-src.zip" to "app/src/main/java/com/example/widgets",
  "app/src/packed/unit-tests-src.zip" to "app/src/test/java"
)
for ((zipPath, checkDir) in packedSources) {
  val z = file(zipPath)
  if (!file(checkDir).exists() && z.exists()) {
    java.util.zip.ZipFile(z).use { zip ->
      for (entry in zip.entries().asSequence()) {
        val target = file("app/src/${entry.name}")
        if (entry.isDirectory) {
          target.mkdirs()
        } else {
          target.parentFile?.mkdirs()
          zip.getInputStream(entry).use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        }
      }
    }
  }
}

// Bundled Xe native prebuilts (libass, ffmpeg, freetype, fribidi, harfbuzz, fontconfig, expat) kept as tar.gz archives in xe/packed/.
// The .github/workflows/build-apk.yml step "Unpack Xe prebuilts" does the same in CI; this block is for local / Android Studio builds.
val xePrebuiltArchives = listOf(
  "xe/packed/Xe-prebuilts-arm.tar.gz" to listOf("arm64-v8a", "armeabi-v7a"),
  "xe/packed/Xe-prebuilts-x86.tar.gz" to listOf("x86", "x86_64")
)
for ((archivePath, abis) in xePrebuiltArchives) {
  val archiveFile = file(archivePath)
  val ready = abis.all { abi ->
    file("xe/src/main/jniLibs/$abi/libass.so").exists() &&
      file("xe/prebuilt/$abi/include/ass/ass.h").exists()
  }
  if (!ready && archiveFile.exists()) {
    val process = ProcessBuilder("tar", "-xzf", archiveFile.absolutePath, "-C", rootDir.absolutePath)
      .inheritIO()
      .start()
    val exitCode = process.waitFor()
    if (exitCode != 0) {
      throw org.gradle.api.GradleException("Failed to unpack $archivePath (tar exited with code $exitCode)")
    }
  }
}

include(":app")
include(":xe")
