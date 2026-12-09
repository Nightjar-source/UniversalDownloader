# Mirrors the shipped :app release rules. The PoC emulator job runs this
# minified build against the real yt-dlp/CPython runtime, so any reflective
# surface R8 breaks shows up here before an :app release is cut.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault,InnerClasses,EnclosingMethod,Signature
-keep class kotlin.Metadata { *; }
# The instrumented test APK is minified separately from the app APK and resolves
# stdlib members (Lambda, LazyKt, ...) at runtime. Keeping only a few of them
# moved the crash one class further each run, so this CI-only module keeps the
# Kotlin runtime whole. The shipped :app keeps its tight rule set.
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlin.**

-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.yausername.**
-dontwarn com.fasterxml.jackson.**

# The Python runtime is unpacked with Apache Commons IO/Compress; R8 merging
# these into package-less classes made the engine fail at init.
-keep class org.apache.commons.io.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keepnames class org.apache.commons.** { *; }
-keepclassmembers class org.apache.commons.** { *; }

# commons-compress links optional codecs at compile time; they are not shipped
# and are never reached by the zip unzipper.
-dontwarn org.tukaani.xz.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.xerial.snappy.**
-dontwarn org.apache.commons.lang3.**
# AndroidX Test annotations (androidTest APK is minified too).
-dontwarn com.google.errorprone.**
-dontwarn org.checkerframework.**
-dontwarn com.google.j2objc.**

-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.slf4j.impl.**
