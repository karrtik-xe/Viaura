# Keep JNI methods
-keepclasseswithmembernames class io.github.assrender.NativeBridge {
    native <methods>;
}
-keepclasseswithmembernames class io.github.assrender.AssDirectBridge {
    native <methods>;
}

# Keep public API and extractor reflection
-keep class io.github.assrender.** { *; }
-keepclassmembers class androidx.media3.extractor.mkv.MatroskaExtractor {
    *** extractorOutput;
}
