# =====================================================
# Signage Player ProGuard / R8 Rules
# =====================================================

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.signage.player.generated.model.**$$serializer { *; }
-keepclassmembers class com.signage.player.generated.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.signage.player.generated.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OpenAPI Generated APIs & Retrofit2
-keep class com.signage.player.generated.** { *; }
-keepattributes Signature, Exceptions
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn retrofit2.**

# OkHttp3
-dontwarn okhttp3.**
-dontwarn okio.**

# Media3 ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# DeviceAdminReceiver & BootCompletedReceiver
-keep class com.signage.player.service.SignageDeviceAdminReceiver { *; }
-keep class com.signage.player.service.BootCompletedReceiver { *; }

