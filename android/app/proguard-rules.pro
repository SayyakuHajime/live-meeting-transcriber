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

# Keep Glance widget receiver and ActionCallback instantiated by reflection
-keep class lmt.app.widget.LmtWidgetReceiver { *; }
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}

# Strip debug/verbose logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Suppress optional JVM-only platform warnings from OkHttp/Coroutines
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn okhttp3.internal.platform.**
