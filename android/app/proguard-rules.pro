# Keep kotlinx.serialization serializers & DTOs
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class lmt.protocol.**$$serializer { *; }
-keep,includedescriptorclasses class lmt.session.**$$serializer { *; }
-keepclassmembers class lmt.protocol.** {
    *** Companion;
}
-keepclassmembers class lmt.session.** {
    *** Companion;
}

# Keep Jetpack Glance ActionCallback classes instantiated by reflection
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keep class lmt.app.widget.** { *; }

# Suppress optional JVM-only platform warnings from OkHttp/Coroutines
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn okhttp3.internal.platform.**
