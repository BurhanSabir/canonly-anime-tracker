# Project-specific R8 / ProGuard rules for Canonly release builds

# Preserve source file and line numbers for Firebase Crashlytics stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Kotlin & Coroutines
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault
-keepclassmembers class kotlin.Metadata { *; }
-dontwarn kotlinx.coroutines.**

# kotlinx.serialization (AniList, Jikan, WatchOrder, FillerOverrides, DataStore caches)
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.canonly.app.**$$serializer { *; }
-keepclassmembers class com.canonly.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.canonly.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.canonly.app.** { *; }
-keepclassmembers @kotlinx.serialization.Serializable class com.canonly.app.** {
    <fields>;
    <init>(...);
}

# Retrofit & OkHttp
-keepattributes Exceptions
-keep interface com.canonly.app.data.anilist.AniListApi { *; }
-keep interface com.canonly.app.data.jikan.JikanApi { *; }
-keep interface com.canonly.app.data.jikan.JikanSearchApi { *; }
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

# Room entities, DAOs, and database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class com.canonly.app.data.watchlist.** { *; }
-keep @androidx.room.Dao interface com.canonly.app.data.watchlist.** { *; }
-keepclassmembers class com.canonly.app.data.watchlist.CanonlyDatabase { *; }

# Firebase (Auth, Firestore, AI Logic, Remote Config, App Check, Crashlytics, Analytics)
-keepclassmembers class * implements com.google.firebase.firestore.DocumentSnapshot { *; }
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# AndroidX Credentials & Google Sign-In
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**

# WorkManager workers
-keep public class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Jetpack Glance widgets & ActionCallback
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver {
    public <init>();
}
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}

# Strip debug/verbose/info logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int i(...);
    public static int d(...);
    public static int w(...);
    public static int e(...);
}
