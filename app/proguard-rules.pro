# Release keep rules for R8 (full mode). Verified by CI task
# :app:minifyReleaseWithR8 — no local Gradle build in this environment.
#
# Names stay readable: the engine's Python unzipper surfaces class names in its
# errors, and obfuscated names made those errors unactionable. R8 still removes
# all unused classes/methods; only renaming is disabled.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault,InnerClasses,EnclosingMethod,Signature
-keep class kotlin.Metadata { *; }
# Kotlin lambdas and the androidTest process both resolve their base classes from
# the shipped APK; never let R8 remove them.
-keep class kotlin.jvm.internal.** { *; }
#
# Kotlin serialization generated serializers are looked up reflectively.
-keep,includedescriptorclasses class com.karrar.downloadmanager.**$$serializer { *; }
-keepclassmembers class com.karrar.downloadmanager.** { *** Companion; }
-keepclasseswithmembers class com.karrar.downloadmanager.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Room-generated implementations are created by reflection.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.karrar.downloadmanager.core.database.** { *; }
# Domain/model types cross serialization and UI boundaries.
-keep class com.karrar.downloadmanager.core.model.** { *; }
# youtubedl-android boots a bundled Python runtime through JNI and parses its
# JSON with Jackson reflectively. Keep the wrapper + Jackson models.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.yausername.**
-dontwarn com.fasterxml.jackson.**
# The Python runtime is unpacked with Apache Commons IO/Compress. R8 used to
# merge these into short, package-less classes and the engine then died at init
# with an obfuscated class name as the message (NoClassDefFoundError: no0).
# Keep the whole reflective surface, names included.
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
-dontwarn com.google.errorprone.**
-dontwarn org.checkerframework.**
-dontwarn com.google.j2objc.**
# Media3 / OkHttp use reflection/service loading on some OEM paths.
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.slf4j.impl.**
