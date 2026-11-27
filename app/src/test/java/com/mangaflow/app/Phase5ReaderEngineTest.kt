package com.mangaflow.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.room.Room
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.local.database.migration.DatabaseMigrations
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.presentation.reader.ReaderScreen
import com.mangaflow.app.presentation.reader.ReaderSessionModel
import com.mangaflow.app.presentation.reader.ReaderViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase5ReaderEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `reader controls navigate pages across HorizontalPager and VerticalScroll, toggle direction, scale, zoom, and fullscreen`() {
        val app = composeRule.activity.application as MangaFlowApplication
        val testContainer = DefaultAppContainer(
            context = app,
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
        app.container = testContainer

        try {
            val cbzFile = createSampleArchive(
                fileName = "Starlight_Courier_Ch1.cbz",
                series = "Starlight Courier",
                chapterTitle = "Chapter 1 — Midnight Post",
                chapterNumber = 1,
                pageCount = 4
            )
            runBlocking {
                val res = testContainer.localImportRepository.importDocuments(listOf(Uri.fromFile(cbzFile)))
                assertTrue(res is AppResult.Success)
            }

            // Open Library -> Manga Detail -> Reader
            composeRule.onNodeWithTag("nav_tab_library").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Starlight Courier").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Starlight Courier").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("detail_open_reader_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("detail_open_reader_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 1 / 4").fetchSemanticsNodes().isNotEmpty()
            }

            // Verify Vertical Scroll mode starts active and advances page cleanly
            composeRule.onNodeWithTag("reader_mode_chip_vertical_scroll").assertIsSelected()
            composeRule.onNodeWithText("Page 1 / 4").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_next_page_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 2 / 4").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Page 2 / 4").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_prev_page_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 1 / 4").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Page 1 / 4").assertIsDisplayed()

            // Verify scale toggle switches FIT_SCREEN -> FIT_WIDTH -> FIT_SCREEN
            composeRule.onNodeWithTag("reader_scale_toggle_button").assertIsDisplayed()
            composeRule.onNodeWithText("Fit screen").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_scale_toggle_button").performClick()
            composeRule.onNodeWithText("Fit width").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_scale_toggle_button").performClick()
            composeRule.onNodeWithText("Fit screen").assertIsDisplayed()

            // Switch to Horizontal Pager mode (RTL default) and navigate via buttons and swipe
            composeRule.onNodeWithTag("reader_mode_chip_horizontal_pager").performClick()
            composeRule.onNodeWithTag("reader_mode_chip_horizontal_pager").assertIsSelected()
            composeRule.onNodeWithTag("reader_next_page_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 2 / 4").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Page 2 / 4").assertIsDisplayed()

            // In RTL reverseLayout, swiping right advances to next page (Page 3)
            composeRule.onNodeWithTag("reader_canvas_tap_area").performTouchInput {
                swipeRight(startX = 200f, endX = 1000f)
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 3 / 4").fetchSemanticsNodes().isNotEmpty()
            }

            // Toggle Reading Direction to LTR and swipe left -> Page 4
            composeRule.onNodeWithTag("reader_direction_button").performClick()
            composeRule.onNodeWithText("LTR").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_canvas_tap_area").performTouchInput {
                swipeLeft()
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 4 / 4").fetchSemanticsNodes().isNotEmpty()
            }

            // Previous page button brings us back to Page 3
            composeRule.onNodeWithTag("reader_prev_page_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 3 / 4").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Page 3 / 4").assertIsDisplayed()

            // Double-tap zoom shows Reset Zoom chip, clicking resets zoom
            composeRule.onNodeWithTag("reader_canvas_tap_area").performTouchInput {
                doubleClick(center)
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("reader_reset_zoom_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("reader_reset_zoom_button").performClick()
            composeRule.onNodeWithTag("reader_reset_zoom_button").assertDoesNotExist()

            // Fullscreen button hides HUD and tapping center restores HUD
            composeRule.onNodeWithTag("reader_fullscreen_button").performClick()
            composeRule.onNodeWithTag("reader_top_hud").assertDoesNotExist()
            composeRule.onNodeWithTag("reader_canvas_tap_area").performClick()
            composeRule.onNodeWithTag("reader_top_hud").assertIsDisplayed()

            // Verify reading progress saved in Room and PLAN_TO_READ promoted to READING
            composeRule.waitUntil(timeoutMillis = 5_000) {
                runBlocking {
                    val mangaId = testContainer.mangaRepository.getMangaIdBySourceKey(
                        MangaSource.LOCAL_SOURCE_ID,
                        "local-series:starlight courier"
                    ) ?: return@runBlocking false
                    val manga = testContainer.mangaRepository.getMangaById(mangaId)
                    val ch = testContainer.chapterRepository.observeChaptersForManga(mangaId).first().single()
                    val progress = testContainer.readingProgressRepository.getProgressForChapter(ch.id)
                    manga?.status == ReadingStatus.READING && progress?.currentPage == 3
                }
            }
        } finally {
            composeRule.activityRule.scenario.close()
            testContainer.database.close()
        }
    }

    @Test
    fun `resumes exact page and scrollOffset from Room after simulated app restart`() {
        val dbFile = File(tempFolder.root, "reader_restart_resume.db")
        fun buildDb(ctx: Context): MangaFlowDatabase = Room.databaseBuilder(
            ctx.applicationContext,
            MangaFlowDatabase::class.java,
            dbFile.absolutePath
        )
            .allowMainThreadQueries()
            .addMigrations(*DatabaseMigrations.ALL)
            .build()

        val cbzFile = createSampleArchive(
            fileName = "Harbor_Echo_Ch1.cbz",
            series = "Harbor Echo",
            chapterTitle = "Chapter 1 — Beacon",
            chapterNumber = 1,
            pageCount = 5
        )

        val app = composeRule.activity.application as MangaFlowApplication
        val firstContainer = DefaultAppContainer(context = app, databaseProvider = ::buildDb)
        val mangaId: Long
        val chapterId: Long
        runBlocking {
            val importRes = firstContainer.localImportRepository.importDocuments(listOf(Uri.fromFile(cbzFile)))
            assertTrue(importRes is AppResult.Success)
            mangaId = firstContainer.mangaRepository.observeLibraryManga().first().single().id
            chapterId = firstContainer.chapterRepository.observeChaptersForManga(mangaId).first().single().id

            firstContainer.readingProgressRepository.recordProgress(
                mangaId = mangaId,
                chapterId = chapterId,
                currentPage = 4,
                totalPages = 5,
                scrollOffset = 185
            )
            val saved = firstContainer.readingProgressRepository.getProgressForChapter(chapterId)
            assertEquals(4, saved?.currentPage)
            assertEquals(185, saved?.scrollOffset)
        }
        firstContainer.database.close()

        // Reopen fresh database + container simulating cold restart
        val restartedContainer = DefaultAppContainer(context = app, databaseProvider = ::buildDb)
        app.container = restartedContainer
        try {
            val restartedVm = ReaderViewModel(
                mangaRepository = restartedContainer.mangaRepository,
                chapterRepository = restartedContainer.chapterRepository,
                readingProgressRepository = restartedContainer.readingProgressRepository,
                chapterPageLoader = restartedContainer.chapterPageLoader
            )
            val restoredSession = runBlocking {
                restartedVm.observeSession(mangaId, chapterId).first { it != null } as UiLoadState.Success
            }.data

            assertEquals(4, restoredSession.initialPage)
            assertEquals(185, restoredSession.initialScrollOffset)

            // Verify ReaderScreen opens straight to Page 4 / 5 via navigation
            composeRule.onNodeWithTag("nav_tab_library").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Harbor Echo").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Harbor Echo").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("detail_open_reader_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("detail_open_reader_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 4 / 5").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Page 4 / 5").assertIsDisplayed()
        } finally {
            composeRule.activityRule.scenario.close()
            restartedContainer.database.close()
        }
    }

    @Test
    fun `prev and next chapter buttons switch cleanly between imported chapters`() {
        val app = composeRule.activity.application as MangaFlowApplication
        val testContainer = DefaultAppContainer(
            context = app,
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
        app.container = testContainer

        try {
            val ch1Zip = createSampleArchive(
                fileName = "Glass_Rail_Ch1.zip",
                series = "Glass Rail",
                chapterTitle = "Chapter 1 — Departure",
                chapterNumber = 1,
                pageCount = 2
            )
            val ch2Zip = createSampleArchive(
                fileName = "Glass_Rail_Ch2.zip",
                series = "Glass Rail",
                chapterTitle = "Chapter 2 — Tunnel",
                chapterNumber = 2,
                pageCount = 3
            )
            runBlocking {
                val res = testContainer.localImportRepository.importDocuments(
                    listOf(Uri.fromFile(ch1Zip), Uri.fromFile(ch2Zip))
                )
                assertTrue(res is AppResult.Success)
            }

            composeRule.onNodeWithTag("nav_tab_library").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Glass Rail").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Glass Rail").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Chapter 1 — Departure").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Chapter 1 — Departure").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 1 / 2").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("reader_prev_chapter_button").assertIsNotEnabled()
            composeRule.onNodeWithTag("reader_next_chapter_button").assertIsEnabled()

            // Jump to Chapter 2 (3 pages)
            composeRule.onNodeWithTag("reader_next_chapter_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 1 / 3").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("reader_prev_chapter_button").assertIsEnabled()
            composeRule.onNodeWithTag("reader_next_chapter_button").assertIsNotEnabled()

            // Return to Chapter 1 (2 pages)
            composeRule.onNodeWithTag("reader_prev_chapter_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText("Page 1 / 2").fetchSemanticsNodes().isNotEmpty()
            }

            // Back button returns cleanly to MangaDetailScreen because replaceCurrent = true was used
            composeRule.onNodeWithTag("nav_back_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("screen_manga_detail").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("screen_manga_detail").assertIsDisplayed()
        } finally {
            composeRule.activityRule.scenario.close()
            testContainer.database.close()
        }
    }

    private fun createSampleArchive(
        fileName: String,
        series: String,
        chapterTitle: String,
        chapterNumber: Int,
        pageCount: Int
    ): File {
        val file = File(tempFolder.root, fileName)
        val pngBytes = ByteArrayOutputStream().also { out ->
            val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.rgb(35, 95, 165))
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            bmp.recycle()
        }.toByteArray()

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("ComicInfo.xml"))
            zip.write(
                """
                <ComicInfo>
                    <Series>$series</Series>
                    <Title>$chapterTitle</Title>
                    <Number>$chapterNumber</Number>
                    <Writer>Haruka Takeda</Writer>
                </ComicInfo>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
            repeat(pageCount) { idx ->
                zip.putNextEntry(ZipEntry("page_${idx + 1}.png"))
                zip.write(pngBytes)
                zip.closeEntry()
            }
        }
        return file
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase5ReaderErrorStateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = androidx.compose.ui.test.junit4.createComposeRule()

    @Test
    fun `missing or unreadable page URI displays graceful page error state with retry button`() {
        val missingFileUri = Uri.fromFile(File(tempFolder.root, "does_not_exist.png")).toString()
        val brokenSession = ReaderSessionModel(
            mangaId = 99L,
            chapterId = 101L,
            mangaTitle = "Broken Source Test",
            chapterTitle = "Chapter 1",
            totalPages = 1,
            initialPage = 1,
            pages = listOf(ReaderPageSource.DirectUri(missingFileUri))
        )

        composeRule.setContent {
            com.mangaflow.app.core.designsystem.theme.MangaFlowTheme {
                ReaderScreen(
                    mangaId = 99L,
                    chapterId = 101L,
                    onNavigateBack = {},
                    readerPreferences = ReaderPreferences(
                        defaultMode = ReaderMode.SINGLE_PAGE,
                        readingDirection = ReadingDirection.LEFT_TO_RIGHT,
                        background = ReaderBackground.OBSIDIAN,
                        scaleType = ReaderScaleType.FIT_SCREEN
                    ),
                    loadState = UiLoadState.Success(brokenSession)
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("reader_page_error_1", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Failed to load page 1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("reader_page_retry_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("reader_page_retry_1", useUnmergedTree = true).performClick()
    }
}
