# MangaFlow ProGuard / R8 rules

# Keep Kotlinx Serialization generated serializers (Navigation Compose routes, Backup payloads, Source DTOs)
-keepattributes *Annotation*, InnerClasses, Signature, RuntimeVisibleAnnotations
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mangaflow.app.**$$serializer { *; }
-keepclassmembers class com.mangaflow.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.mangaflow.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room database, entities, projections, and enum converters intact under R8
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class com.mangaflow.app.data.local.database.entity.** { *; }
-keep class com.mangaflow.app.data.local.database.model.** { *; }
-keepclassmembers enum com.mangaflow.app.domain.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep Coil custom fetcher, mapper, and keyer components
-keep class com.mangaflow.app.data.image.** { *; }

# Keep security policy, bounded I/O, and encrypted credential store components
-keep class com.mangaflow.app.core.security.** { *; }

# Keep WorkManager workers & Jsoup HTML nodes cleanly under R8
-keep class com.mangaflow.app.data.sync.** { *; }
-dontwarn org.jsoup.nodes.Entities

# Keep dynamically loaded Mihon/Tachiyomi extension host APIs and runtime dependencies intact under R8
-keep class eu.kanade.tachiyomi.** { *; }
-keep interface eu.kanade.tachiyomi.** { *; }
-keep class uy.kohesive.injekt.** { *; }
-keep interface uy.kohesive.injekt.** { *; }
-keep class * extends uy.kohesive.injekt.api.FullTypeReference { *; }
-keep class * implements uy.kohesive.injekt.api.TypeReference { *; }
-keep class rx.** { *; }
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-keep class okio.** { *; }
-keep interface okio.** { *; }
-keep class com.squareup.zstd.** { *; }
-keep class org.jsoup.** { *; }
-keep class androidx.preference.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class kotlinx.serialization.** { *; }

-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn rx.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.jspecify.annotations.**
-dontwarn javax.annotation.**
-dontwarn sun.misc.Unsafe
-dontwarn java.lang.invoke.StringConcatFactory
