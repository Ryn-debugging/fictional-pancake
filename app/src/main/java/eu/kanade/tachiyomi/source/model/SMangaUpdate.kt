package eu.kanade.tachiyomi.source.model

/**
 * Combined manga details and chapter list update payload introduced in `tachiyomix 1.6`.
 */
class SMangaUpdate(
    val manga: SManga,
    val chapters: List<SChapter>
)
