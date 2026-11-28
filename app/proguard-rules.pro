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
