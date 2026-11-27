package com.mangaflow.app.core.di

import android.content.Context
import com.mangaflow.app.core.common.DefaultDispatcherProvider
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.repository.InMemoryThemePreferencesRepository
import com.mangaflow.app.data.repository.RoomCategoryRepository
import com.mangaflow.app.data.repository.RoomChapterRepository
import com.mangaflow.app.data.repository.RoomDownloadRepository
import com.mangaflow.app.data.repository.RoomMangaRepository
import com.mangaflow.app.data.repository.RoomMangaSourceRepository
import com.mangaflow.app.data.repository.RoomReadingProgressRepository
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.DownloadRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.MangaSourceRepository
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import com.mangaflow.app.domain.repository.ThemePreferencesRepository

/**
 * Root constructor-based dependency injection container for MangaFlow.
 * Exposes domain abstractions and database repositories to ViewModels while allowing
 * clean substitution with in-memory databases or fakes in tests.
 */
interface AppContainer {
    val applicationContext: Context
    val dispatchers: DispatcherProvider
    val database: MangaFlowDatabase
    val themePreferencesRepository: ThemePreferencesRepository
    val mangaSourceRepository: MangaSourceRepository
    val mangaRepository: MangaRepository
    val chapterRepository: ChapterRepository
    val readingProgressRepository: ReadingProgressRepository
    val categoryRepository: CategoryRepository
    val downloadRepository: DownloadRepository
}

/**
 * Production [AppContainer] wired once in [com.mangaflow.app.MangaFlowApplication].
 * Lazily initializes [MangaFlowDatabase] so cold startup remains fast and non-blocking.
 */
class DefaultAppContainer(
    context: Context,
    databaseProvider: ((Context) -> MangaFlowDatabase)? = null
) : AppContainer {

    override val applicationContext: Context = context.applicationContext

    override val dispatchers: DispatcherProvider = DefaultDispatcherProvider()

    override val database: MangaFlowDatabase by lazy {
        databaseProvider?.invoke(applicationContext)
            ?: MangaFlowDatabase.buildPersistent(applicationContext)
    }

    override val themePreferencesRepository: ThemePreferencesRepository =
        InMemoryThemePreferencesRepository()

    override val mangaSourceRepository: MangaSourceRepository by lazy {
        RoomMangaSourceRepository(
            sourceDao = database.mangaSourceDao(),
            dispatchers = dispatchers
        )
    }

    override val mangaRepository: MangaRepository by lazy {
        RoomMangaRepository(
            mangaDao = database.mangaDao(),
            sourceDao = database.mangaSourceDao(),
            dispatchers = dispatchers
        )
    }

    override val chapterRepository: ChapterRepository by lazy {
        RoomChapterRepository(
            chapterDao = database.chapterDao(),
            dispatchers = dispatchers
        )
    }

    override val readingProgressRepository: ReadingProgressRepository by lazy {
        RoomReadingProgressRepository(
            progressDao = database.readingProgressDao(),
            dispatchers = dispatchers
        )
    }

    override val categoryRepository: CategoryRepository by lazy {
        RoomCategoryRepository(
            categoryDao = database.categoryDao(),
            dispatchers = dispatchers
        )
    }

    override val downloadRepository: DownloadRepository by lazy {
        RoomDownloadRepository(
            downloadDao = database.downloadDao(),
            dispatchers = dispatchers
        )
    }
}
