package com.mangaflow.app.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mangaflow.app.data.local.database.converter.MangaFlowTypeConverters
import com.mangaflow.app.data.local.database.dao.CategoryDao
import com.mangaflow.app.data.local.database.dao.ChapterDao
import com.mangaflow.app.data.local.database.dao.DownloadDao
import com.mangaflow.app.data.local.database.dao.MangaDao
import com.mangaflow.app.data.local.database.dao.MangaSourceDao
import com.mangaflow.app.data.local.database.dao.ReadingProgressDao
import com.mangaflow.app.data.local.database.entity.CategoryEntity
import com.mangaflow.app.data.local.database.entity.ChapterEntity
import com.mangaflow.app.data.local.database.entity.DownloadEntity
import com.mangaflow.app.data.local.database.entity.MangaCategoryCrossRef
import com.mangaflow.app.data.local.database.entity.MangaEntity
import com.mangaflow.app.data.local.database.entity.MangaSourceEntity
import com.mangaflow.app.data.local.database.entity.ReadingProgressEntity
import com.mangaflow.app.data.local.database.migration.DatabaseMigrations
import com.mangaflow.app.domain.model.MangaSource

@Database(
    entities = [
        MangaSourceEntity::class,
        com.mangaflow.app.data.local.database.entity.WatchedFolderEntity::class,
        MangaEntity::class,
        ChapterEntity::class,
        ReadingProgressEntity::class,
        CategoryEntity::class,
        MangaCategoryCrossRef::class,
        DownloadEntity::class
    ],
    version = MangaFlowDatabase.SCHEMA_VERSION,
    exportSchema = true
)
@TypeConverters(MangaFlowTypeConverters::class)
abstract class MangaFlowDatabase : RoomDatabase() {

    abstract fun mangaSourceDao(): MangaSourceDao
    abstract fun mangaDao(): MangaDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun categoryDao(): CategoryDao
    abstract fun downloadDao(): DownloadDao

    abstract fun watchedFolderDao(): com.mangaflow.app.data.local.database.dao.WatchedFolderDao

    companion object {
        const val DATABASE_NAME: String = "mangaflow.db"
        const val SCHEMA_VERSION: Int = 5

        /**
         * Builds a persistent [MangaFlowDatabase] backed by explicit [DatabaseMigrations]
         * and pre-seeded with the built-in `LOCAL` [MangaSource].
         * Never uses `fallbackToDestructiveMigration()`.
         */
        fun buildPersistent(
            context: Context,
            databaseName: String = DATABASE_NAME
        ): MangaFlowDatabase = Room.databaseBuilder(
            context.applicationContext,
            MangaFlowDatabase::class.java,
            databaseName
        )
            .addMigrations(*DatabaseMigrations.ALL)
            .addCallback(SeedLocalSourceCallback)
            .build()

        /**
         * Builds an in-memory [MangaFlowDatabase] for fast isolated unit/DAO tests,
         * pre-seeded with the built-in `LOCAL` [MangaSource].
         */
        fun buildInMemory(context: Context): MangaFlowDatabase = Room.inMemoryDatabaseBuilder(
            context.applicationContext,
            MangaFlowDatabase::class.java
        )
            .allowMainThreadQueries()
            .addMigrations(*DatabaseMigrations.ALL)
            .addCallback(SeedLocalSourceCallback)
            .build()

        internal object SeedLocalSourceCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                seedLocalSource(db)
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                seedLocalSource(db)
            }

            private fun seedLocalSource(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `manga_sources`
                    (`source_id`, `name`, `kind`, `language_code`, `base_url`, `is_enabled`, `sort_order`, `created_at`, `connector_type`, `allow_local_cleartext_http`, `timeout_millis`, `max_page_size`, `is_archived`)
                    VALUES ('${MangaSource.LOCAL_SOURCE_ID}', 'Local Storage', 'LOCAL', 'multi', NULL, 1, 0, 0, 'LOCAL', 0, 10000, 20, 0)
                    """.trimIndent()
                )
            }
        }
    }
}
