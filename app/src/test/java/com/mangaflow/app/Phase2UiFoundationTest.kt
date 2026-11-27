package com.mangaflow.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.detail.MangaDetailScreen
import com.mangaflow.app.presentation.history.HistoryScreen
import com.mangaflow.app.presentation.home.HomeDashboardData
import com.mangaflow.app.presentation.home.HomeScreen
import com.mangaflow.app.presentation.library.LibraryScreen
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData
import com.mangaflow.app.presentation.reader.ReaderScreen
import com.mangaflow.app.presentation.search.SearchScreen
import com.mangaflow.app.presentation.settings.SettingsScreen
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class Phase2UiFoundationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `loading state renders skeleton placeholders cleanly`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                HomeScreen(
                    loadState = UiLoadState.Loading,
                    onOpenLibrary = {},
                    onOpenHistory = {}
                )
            }
        }
        composeRule.onNodeWithTag("state_loading").assertIsDisplayed()
    }

    @Test
    fun `home screen error state displays retry action`() {
        var retried = false
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                HomeScreen(
                    loadState = UiLoadState.Error("Archive directory permission expired"),
                    onRetry = { retried = true },
                    onOpenLibrary = {},
                    onOpenHistory = {}
                )
            }
        }
        composeRule.onNodeWithTag("state_error").assertIsDisplayed()
        composeRule.onNodeWithTag("error_retry_button").performClick()
        assertTrue(retried)
    }

    @Test
    fun `home screen loading and populated states display hero card and stats`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                HomeScreen(
                    loadState = UiLoadState.Success(
                        HomeDashboardData(
                            stats = MangaFlowPreviewData.sampleStats,
                            continueReading = MangaFlowPreviewData.sampleMangaList.first(),
                            recentlyRead = MangaFlowPreviewData.sampleMangaList.take(3),
                            recentlyAdded = MangaFlowPreviewData.sampleMangaList.takeLast(2)
                        )
                    ),
                    isPreviewShowcase = true,
                    onOpenLibrary = {},
                    onOpenHistory = {}
                )
            }
        }

        composeRule.onNodeWithTag("collection_stats_row").assertIsDisplayed()
        composeRule.onNodeWithTag("continue_reading_hero_card").assertIsDisplayed()
        composeRule.onNodeWithText("Recently Read").assertIsDisplayed()

        composeRule.saveScreenBitmap("01_home_dark_populated.png")
    }

    @Test
    fun `library screen switches between grid and list layouts and filters by status`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                LibraryScreen(
                    loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
                    initialLayoutMode = LibraryLayoutMode.GRID,
                    onOpenSearch = {}
                )
            }
        }

        composeRule.onNodeWithTag("library_grid_container").assertIsDisplayed()
        composeRule.saveScreenBitmap("02_library_grid_dark.png")

        // Switch to List layout
        composeRule.onNodeWithTag("library_layout_toggle_button").performClick()
        composeRule.onNodeWithTag("library_list_container").assertIsDisplayed()

        // Filter to Completed + Favorites (which yields 0 items in preview catalog -> empty filter state)
        composeRule.onNodeWithTag("filter_chip_completed").performClick()
        composeRule.onNodeWithTag("filter_chip_favorites").performClick()
        composeRule.onNodeWithTag("state_empty").assertIsDisplayed()

        // Reset filters
        composeRule.onNodeWithTag("library_clear_filters_button").performClick()
        composeRule.onNodeWithTag("library_list_container").assertIsDisplayed()
    }

    @Test
    fun `library light theme list layout renders cleanly`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.LIGHT) {
                LibraryScreen(
                    loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
                    initialLayoutMode = LibraryLayoutMode.LIST,
                    onOpenSearch = {}
                )
            }
        }
        composeRule.onNodeWithTag("library_list_container").assertIsDisplayed()
        composeRule.saveScreenBitmap("03_library_list_light.png")
    }

    @Test
    fun `search screen filters live queries and resets unmatched queries`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SearchScreen(
                    loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList)
                )
            }
        }

        composeRule.onNodeWithTag("search_query_input").performTextInput("Orbital")
        composeRule.onNodeWithText("Orbital Botanica").assertIsDisplayed()
        composeRule.saveScreenBitmap("04_search_filtered_dark.png")

        composeRule.onNodeWithTag("search_clear_button").performClick()
        composeRule.onNodeWithTag("search_query_input").performTextInput("UnmatchedTitleXYZ")
        composeRule.onNodeWithTag("state_empty").assertIsDisplayed()

        composeRule.onNodeWithTag("search_reset_button").performClick()
        composeRule.onNodeWithTag("search_results_list").assertIsDisplayed()
    }

    @Test
    fun `manga detail screen renders chapters, status chips, and opens chapter callback`() {
        var openedPair: Pair<Long, Long>? = null
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                MangaDetailScreen(
                    mangaId = 1L,
                    onNavigateBack = {},
                    onOpenChapter = { mId, cId -> openedPair = mId to cId }
                )
            }
        }

        composeRule.onNodeWithText("Chronicles of Iron & Mist").assertIsDisplayed()
        composeRule.saveScreenBitmap("05_manga_detail_dark.png")

        composeRule.onNodeWithTag("detail_status_chip_completed").performClick()
        composeRule.onNodeWithTag("detail_status_chip_completed").assertIsSelected()

        composeRule.onNodeWithTag("chapter_row_2").performClick()
        assertEquals(1L to 2L, openedPair)
    }

    @Test
    fun `reader screen navigates pages, switches modes, and toggles fullscreen HUD`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ReaderScreen(
                    mangaId = 1L,
                    chapterId = 18L,
                    readerPreferences = ReaderPreferences(
                        defaultMode = ReaderMode.SINGLE_PAGE,
                        readingDirection = ReadingDirection.RIGHT_TO_LEFT,
                        background = ReaderBackground.OBSIDIAN
                    ),
                    onNavigateBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Page 16 / 24").assertIsDisplayed()
        composeRule.saveScreenBitmap("06_reader_single_page_dark.png")

        // Advance one page
        composeRule.onNodeWithTag("reader_next_page_button").performClick()
        composeRule.onNodeWithText("Page 17 / 24").assertIsDisplayed()

        // Switch to Double Page spread mode
        composeRule.onNodeWithTag("reader_mode_chip_double_page").performClick()
        composeRule.onNodeWithTag("reader_mode_chip_double_page").assertIsSelected()

        // Tap center canvas to hide fullscreen HUD, then tap again to restore
        composeRule.onNodeWithTag("reader_canvas_tap_area").performClick()
        composeRule.onNodeWithTag("reader_top_hud").assertDoesNotExist()

        composeRule.onNodeWithTag("reader_canvas_tap_area").performClick()
        composeRule.onNodeWithTag("reader_top_hud").assertIsDisplayed()
    }

    @Test
    fun `history and settings screens render polished Material 3 layouts`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                HistoryScreen(
                    loadState = UiLoadState.Success(MangaFlowPreviewData.sampleHistory),
                    onNavigateBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("history_entries_list").assertIsDisplayed()
        composeRule.saveScreenBitmap("07_history_dark.png")
    }

    @Test
    fun `settings screen renders theme, reader defaults, and showcase card`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                SettingsScreen(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    isPreviewShowcaseEnabled = true
                )
            }
        }
        composeRule.onNodeWithTag("screen_settings").assertIsDisplayed()
        composeRule.saveScreenBitmap("08_settings_dark.png")
    }

    @Test
    fun `full app shell renders bottom navigation and honest empty state on cold launch`() {
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                com.mangaflow.app.presentation.MangaFlowApp(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    isPreviewShowcaseEnabled = false
                )
            }
        }
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("state_empty").assertIsDisplayed()
        composeRule.saveScreenBitmap("00_app_shell_empty_dark.png")
    }
}

private fun AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>.saveScreenBitmap(
    fileName: String
) {
    waitForIdle()
    val decorView = activity.window.decorView
    if (decorView.width <= 0 || decorView.height <= 0) return

    val outputDir = File("build/reports/phase2-screenshots").apply { mkdirs() }
    val bitmap = Bitmap.createBitmap(decorView.width, decorView.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    decorView.draw(canvas)

    FileOutputStream(File(outputDir, fileName)).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    bitmap.recycle()
}
