package com.mangaflow.app.data.extension

import dalvik.system.PathClassLoader

/**
 * Child-first [PathClassLoader] for loading Mihon/Tachiyomi-compatible extension APKs.
 *
 * Host runtime and shim packages (`eu.kanade.tachiyomi.*`, `uy.kohesive.injekt.*`, `rx.*`,
 * `okhttp3.*`, `okio.*`, `org.jsoup.*`, `kotlin.*`, `kotlinx.*`, Android/JDK classes) are always
 * resolved parent-first so extension code shares the exact host API types without `ClassCastException`.
 * Extension-local classes and bundled helper libraries are resolved child-first.
 */
class ChildFirstPathClassLoader(
    dexPath: String,
    librarySearchPath: String?,
    parent: ClassLoader
) : PathClassLoader(dexPath, librarySearchPath, parent) {

    @Throws(ClassNotFoundException::class)
    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        val loaded = findLoadedClass(name)
        if (loaded != null) return loaded

        if (shouldLoadParentFirst(name)) {
            return super.loadClass(name, resolve)
        }

        return try {
            findClass(name).also { cls ->
                if (resolve) resolveClass(cls)
            }
        } catch (_: ClassNotFoundException) {
            super.loadClass(name, resolve)
        }
    }

    internal companion object {
        private val PARENT_FIRST_PREFIXES = listOf(
            "java.",
            "javax.",
            "sun.",
            "dalvik.",
            "android.",
            "androidx.",
            "org.xml.",
            "org.w3c.",
            "org.json.",
            "kotlin.",
            "kotlinx.",
            "eu.kanade.tachiyomi.source.",
            "eu.kanade.tachiyomi.network.",
            "eu.kanade.tachiyomi.util.",
            "uy.kohesive.injekt.",
            "rx.",
            "okhttp3.",
            "okio.",
            "org.jsoup.",
            "com.mangaflow."
        )

        fun shouldLoadParentFirst(className: String): Boolean {
            if (className.startsWith("eu.kanade.tachiyomi.extension.")) return false
            return PARENT_FIRST_PREFIXES.any { prefix -> className.startsWith(prefix) }
        }
    }
}
