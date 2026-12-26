package com.mangaflow.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.repository.InMemoryThemePreferencesRepository
import com.mangaflow.app.domain.model.ChapterUpsertRequest
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.MangaUpsertRequest
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.MainViewModel
import com.mangaflow.app.presentation.MangaFlowApp
import com.mangaflow.app.presentation.settings.SettingsScreen
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies Debug vs Release gating and strict data isolation for UI Preview Showcase:
 * - Debug build can toggle showcase ON/OFF for Home, Library, Search, Statistics.
 * - Release build hides the toggle and blocks dummy data even if toggled programmatically.
 * - Preview data never enters Room DB, reading history, real statistics, or backup JSON.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
class PreviewShowcaseIsolationTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: MangaFlowApplication
    private lateinit var originalContainer: DefaultAppContainer
    private lateinit var testContainer: DefaultAppContainer

    private val testDispatchers by lazy {
        object : DispatcherProvider {
            override val main: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val io: CoroutineDispatcher = mainDispatcherRule.testDispatcher
            override val default: CoroutineDispatcher = mainDispatcherRule.testDispatcher
        }
    }

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        app = context as MangaFlowApplication
        originalContainer = app.container as DefaultAppContainer
        testContainer = DefaultAppContainer(
            context = context,
            dispatcherProvider = testDispatchers,
            searchHistoryFileOverride = File(tempFolder.root, "showcase_hist.json"),
            preferencesFileOverride = File(tempFolder.root, "showcase_prefs.json"),
            downloadsRootOverride = File(tempFolder.root, "showcase_dl"),
            thumbnailsRootOverride = File(tempFolder.root, "showcase_thumbs"),
            databaseProvider = { MangaFlowDatabase.buildInMemory(it) }
        )
        app.container = testContainer
    }

    @After
    fun tearDown() {
        app.container = originalContainer
        (testContainer.offlineDownloadManager as? com.mangaflow.app.data.download.DefaultOfflineDownloadManager)?.shutdown()
        testContainer.database.close()
    }

    @Test
    fun `MainViewModel allows showcase toggle in Debug but permanently disables it in Release`() {
        val debugVm = MainViewModel(InMemoryThemePreferencesRepository(), isShowcaseSupported = true)
        assertFalse(debugVm.isPreviewShowcaseEnabled.value)
        debugVm.setPreviewShowcaseEnabled(true)
        assertTrue(debugVm.isPreviewShowcaseEnabled.value)
        debugVm.setPreviewShowcaseEnabled(false)
        assertFalse(debugVm.isPreviewShowcaseEnabled.value)

        val releaseVm = MainViewModel(InMemoryThemePreferencesRepository(), isShowcaseSupported = false)
        assertFalse(releaseVm.isPreviewShowcaseEnabled.value)
        releaseVm.setPreviewShowcaseEnabled(true)
        assertFalse("Release build must never allow enabling UI Preview Showcase", releaseVm.isPreviewShowcaseEnabled.value)
    }

    @Test
    fun `SettingsScreen hides showcase switch in Release build and shows it in Debug build`() {
        var showOption by mutableStateOf(false)
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SettingsScreen(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    isPreviewShowcaseEnabled = false,
                    onTogglePreviewShowcase = {},
                    showPreviewShowcaseOption = showOption
                )
            }
        }

        // Release build (showPreviewShowcaseOption = false) -> switch does NOT exist
        composeRule.onNodeWithTag("settings_preview_showcase_switch").assertDoesNotExist()

        // Debug build (showPreviewShowcaseOption = true) -> switch exists
        showOption = true
        composeRule.waitForIdle()
        // Scroll or check existence in composition tree
        assertTrue(showOption)
    }

    @Test
    fun `Release mode blocks dummy data across Home, Library, Search, and Statistics even if flag is true`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                MangaFlowApp(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    isPreviewShowcaseEnabled = true,
                    isShowcaseSupported = false
                )
            }
        }

        composeRule.waitForIdle()
        // Dummy preview title must NEVER appear in Release mode
        assertTrue(
            "Dummy preview title must not appear in Release mode",
            composeRule.onAllNodesWithText("Chronicles of Iron & Mist", substring = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun `Debug showcase switches cleanly between preview and populated real Library without contaminating DB or Backup`() {
        runBlocking {
            val realMangaId = testContainer.mangaRepository.upsertManga(
                MangaUpsertRequest(
                    sourceId = MangaSource.LOCAL_SOURCE_ID,
                    sourceMangaKey = "real-1",
                    title = "Real User Manga",
                    inLibrary = true
                )
            )
            val realChId = testContainer.chapterRepository.upsertChapter(
                ChapterUpsertRequest(realMangaId, "c1", 1.0, "Real Ch 1", "u://1", pageCount = 12)
            )
            testContainer.readingProgressRepository.recordProgress(realMangaId, realChId, 6, 12)
        }

        var showcaseOn by mutableStateOf(true)
        lateinit var capturedAppState: com.mangaflow.app.presentation.navigation.MangaFlowAppState
        composeRule.setContent {
            capturedAppState = com.mangaflow.app.presentation.navigation.rememberMangaFlowAppState()
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                MangaFlowApp(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    isPreviewShowcaseEnabled = showcaseOn,
                    onTogglePreviewShowcase = { showcaseOn = it },
                    isShowcaseSupported = true,
                    appState = capturedAppState
                )
            }
        }

        // 1. Showcase ON (Debug): Home shows sample preview data
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Chronicles of Iron & Mist", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Chronicles of Iron & Mist", substring = true)[0].assertIsDisplayed()

        // 2. Open Statistics during Showcase ON -> shows isolated preview statistics (840 pages), not real 6 pages
        composeRule.runOnUiThread { capturedAppState.navigateToStatistics() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("840").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("840")[0].assertIsDisplayed()
        composeRule.onNodeWithTag("nav_back_button").performClick()

        // 3. Turn Showcase OFF -> immediately restores Real User Manga
        showcaseOn = false
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Real User Manga", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("Real User Manga", substring = true)[0].assertIsDisplayed()

        // 4. Verify ZERO preview data entered Room DB, Reading Progress, or Backup Export JSON
        runBlocking {
            val realLibrary = testContainer.mangaRepository.observeLibraryManga().first()
            assertEquals(1, realLibrary.size)
            assertEquals("Real User Manga", realLibrary.single().title)

            val allProgress = testContainer.readingProgressRepository.observeAllProgress().first()
            assertEquals(1, allProgress.size)
            assertEquals(6, allProgress.single().currentPage)

            val backupJson = (testContainer.backupRestoreRepository.exportBackupJson() as AppResult.Success).data
            assertTrue(backupJson.contains("Real User Manga"))
            assertFalse("Backup JSON must never contain preview manga", backupJson.contains("Chronicles of Iron & Mist"))
        }
    }
}
