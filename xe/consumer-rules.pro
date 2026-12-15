# Keep JNI methods
-keepclasseswithmembernames class io.github.xe.NativeBridge {
    native <methods>;
}
-keepclasseswithmembernames class io.github.xe.AssDirectBridge {
    native <methods>;
}

# Keep public API and extractor reflection
-keep class io.github.xe.** { *; }
-keepclassmembers class androidx.media3.extractor.mkv.MatroskaExtractor {
    *** extractorOutput;
}
