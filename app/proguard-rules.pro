# Keep rules for release builds. Minification is currently disabled; these rules
# document the required keeps if it is enabled later.
-keep class com.universaldownloader.core.model.** { *; }
-keep class com.universaldownloader.core.database.** { *; }
-dontwarn org.slf4j.impl.**
