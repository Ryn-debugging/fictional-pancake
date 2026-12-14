package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.network.awaitSingle
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import rx.Observable

/**
 * Base interface for Mihon/Tachiyomi-compatible manga sources (`extensions-lib` 1.3–1.5 & `tachiyomix` 1.6).
 */
interface Source {

    val id: Long

    val name: String

    val lang: String
        get() = ""

    val supportsLatest: Boolean
        get() = false

    fun getFilterList(): FilterList = FilterList()

    suspend fun getPopularManga(page: Int): MangasPage =
        throw UnsupportedOperationException("Not implemented")

    suspend fun getLatestUpdates(page: Int): MangasPage =
        throw UnsupportedOperationException("Not implemented")

    suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
        throw UnsupportedOperationException("Not implemented")

    /**
     * Combined suspend API introduced in `tachiyomix 1.6`.
     * Defaults to delegating to [getMangaDetails] and [getChapterList] for 1.3–1.5 extensions.
     */
    suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val updatedManga = if (fetchDetails) getMangaDetails(manga) else manga
        val updatedChapters = if (fetchChapters) getChapterList(updatedManga) else chapters
        return SMangaUpdate(updatedManga, updatedChapters)
    }

    @Deprecated(
        "Use the combined suspend API instead",
        replaceWith = ReplaceWith("getMangaUpdate"),
    )
    fun fetchMangaDetails(manga: SManga): Observable<SManga> =
        throw IllegalStateException("Not used")

    @Suppress("DEPRECATION")
    suspend fun getMangaDetails(manga: SManga): SManga {
        return fetchMangaDetails(manga).awaitSingle()
    }

    @Deprecated(
        "Use the combined suspend API instead",
        replaceWith = ReplaceWith("getMangaUpdate"),
    )
    fun fetchChapterList(manga: SManga): Observable<List<SChapter>> =
        throw IllegalStateException("Not used")

    @Suppress("DEPRECATION")
    suspend fun getChapterList(manga: SManga): List<SChapter> {
        return fetchChapterList(manga).awaitSingle()
    }

    @Deprecated(
        "Use the suspend API instead",
        replaceWith = ReplaceWith("getPageList"),
    )
    fun fetchPageList(chapter: SChapter): Observable<List<Page>> =
        throw IllegalStateException("Not used")

    @Suppress("DEPRECATION")
    suspend fun getPageList(chapter: SChapter): List<Page> {
        return fetchPageList(chapter).awaitSingle()
    }
}
