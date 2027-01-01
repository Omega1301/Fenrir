# Preserve kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.fenrir.manager.data.model.**$$serializer { *; }
-keepclassmembers class com.fenrir.manager.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.fenrir.manager.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# Facebook WebView module JS bridge
-keepclassmembers class com.fenrir.manager.facebook.FenrirShieldBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.fenrir.manager.facebook.FenrirShieldBridge { *; }

