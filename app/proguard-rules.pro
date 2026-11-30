# Keep Hilt generated components
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# Plugin API must stay visible to external .dex plugins
-keep interface com.neartok.app.core.plugin.NearTokPlugin { *; }
-keep interface com.neartok.app.core.plugin.PluginHost { *; }
-keep class com.neartok.app.core.plugin.** { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.neartok.app.**$$serializer { *; }
-keepclassmembers class com.neartok.app.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Media3
-keep class androidx.media3.** { *; }

# QuickJS
-keep class app.cash.quickjs.** { *; }
