# PisteLab R8 / ProGuard rules (AGP 9.5+ R8 Full Mode)

# Preserve generic signatures, inner classes, and runtime annotations for Retrofit, Room, Navigation & Serialization
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault

# Kotlinx Serialization & Type-Safe Navigation Compose (reflective KClass serializer lookup)
-dontnote kotlinx.serialization.AnnotationsKt
-keep,allowobfuscation,allowshrinking @kotlinx.serialization.Serializable class *
-keepnames class app.pistelab.android.ui.navigation.*Route
-keepclassmembers @kotlinx.serialization.Serializable class * {
    static **$* Companion;
    public static ** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class *$$serializer {
    *;
}
-keep,includedescriptorclasses class app.pistelab.android.**$$serializer { *; }
-keep @kotlinx.serialization.Serializable class app.pistelab.android.** { *; }

# Retrofit 2 & Kotlin Coroutines suspend return types
-keep interface app.pistelab.android.data.remote.weather.OpenMeteoApi { *; }
-keep interface app.pistelab.android.data.remote.strava.StravaApi { *; }
-keepclasseswithmembers interface * {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking interface kotlin.coroutines.Continuation
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement

# Room database & KSP-generated implementation lookup
-keep class * extends androidx.room.RoomDatabase { void <init>(); }
-keep class app.pistelab.android.data.local.PisteLabDatabase* { *; }
-keep class app.pistelab.android.data.local.entity.** { *; }
-keep class app.pistelab.android.data.local.dao.** { *; }
-dontwarn androidx.room.paging.**

# WorkManager CoroutineWorker subclasses instantiated via reflection
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class app.pistelab.android.data.remote.SessionEnrichmentWorker { *; }

# MapLibre Native Android SDK (JNI callbacks + Class.forName("org.maplibre.android.ModuleProviderImpl"))
-keep class org.maplibre.android.** { *; }
-keep class org.maplibre.geojson.** { *; }
-keep class org.maplibre.turf.** { *; }
-dontwarn org.maplibre.**
-dontwarn com.mapbox.**

# Play Services Location
-dontwarn com.google.android.gms.**

# Strip verbose/debug/info logs from release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
