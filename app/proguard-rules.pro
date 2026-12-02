# Release keep rules for R8 (full mode). Verified by CI task
# :app:minifyReleaseWithR8 — no local Gradle build in this environment.
#
# Kotlin serialization generated serializers are looked up reflectively.
-keep,includedescriptorclasses class com.universaldownloader.**$$serializer { *; }
-keepclassmembers class com.universaldownloader.** { *** Companion; }
-keepclasseswithmembers class com.universaldownloader.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Room-generated implementations are created by reflection.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.universaldownloader.core.database.** { *; }
# Domain/model types cross serialization and UI boundaries.
-keep class com.universaldownloader.core.model.** { *; }
# Media3 / OkHttp use reflection/service loading on some OEM paths.
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.slf4j.impl.**
