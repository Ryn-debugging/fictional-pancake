package eu.kanade.tachiyomi.source

/**
 * Factory interface for extensions providing multiple [Source] instances from a single APK.
 */
interface SourceFactory {
    fun createSources(): List<Source>
}
