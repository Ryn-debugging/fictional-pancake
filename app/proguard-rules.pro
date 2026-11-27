# MangaFlow ProGuard / R8 rules
# Keep Kotlinx Serialization generated serializers for type-safe Navigation routes
-keepattributes *Annotation*, InnerClasses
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
