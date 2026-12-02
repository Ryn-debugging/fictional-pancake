package com.mangaflow.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.MangaFlowApp
import com.mangaflow.app.presentation.navigation.MangaFlowAppState
import com.mangaflow.app.presentation.navigation.rememberMangaFlowAppState
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MangaFlowActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app launches MainActivity with initialized DI container and displays Home tab`() {
        val app = composeRule.activity.application as MangaFlowApplication
        assertNotNull(app.container)

        composeRule.onNodeWithTag("screen_home").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_home").assertIsSelected()
        composeRule.onNodeWithTag("nav_tab_library").assertIsNotSelected()
    }

    @Test
    fun `bottom navigation switches across Library, Search, Settings, and Home`() {
        composeRule.onNodeWithTag("nav_tab_library").performClick()
        composeRule.onNodeWithTag("screen_library").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_library").assertIsSelected()

        composeRule.onNodeWithTag("nav_tab_search").performClick()
        composeRule.onNodeWithTag("screen_search").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_search").assertIsSelected()

        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("screen_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_settings").assertIsSelected()

        composeRule.onNodeWithTag("nav_tab_home").performClick()
        composeRule.onNodeWithTag("screen_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_home").assertIsSelected()
    }

    @Test
    fun `settings screen switches theme modes cleanly without crashing`() {
        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.onNodeWithTag("theme_chip_dark").assertIsSelected()

        composeRule.onNodeWithTag("theme_chip_light").performClick()
        composeRule.onNodeWithTag("theme_chip_light").assertIsSelected()

        composeRule.onNodeWithTag("theme_chip_system").performClick()
        composeRule.onNodeWithTag("theme_chip_system").assertIsSelected()
    }

    @Test
    fun `secondary History route hides bottom bar and back button restores Home`() {
        composeRule.onNodeWithTag("home_open_history_button").performClick()
        composeRule.onNodeWithTag("screen_history").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertDoesNotExist()

        composeRule.onNodeWithTag("nav_back_button").performClick()
        composeRule.onNodeWithTag("screen_home").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
class MangaFlowSecondaryRoutesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `type-safe MangaDetailRoute and ReaderRoute pass IDs and hide bottom bar`() {
        lateinit var capturedAppState: MangaFlowAppState

        composeRule.setContent {
            val appState = rememberMangaFlowAppState()
            capturedAppState = appState
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                MangaFlowApp(
                    currentThemeMode = ThemeMode.DARK,
                    onSelectThemeMode = {},
                    appState = appState,
                    isPreviewShowcaseEnabled = true
                )
            }
        }

        composeRule.runOnIdle {
            capturedAppState.navigateToMangaDetail(mangaId = 42L)
        }
        composeRule.onNodeWithTag("screen_manga_detail").assertIsDisplayed()
        composeRule.onNodeWithText("Manga ID: 42").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertDoesNotExist()

        composeRule.onNodeWithTag("detail_open_reader_button").performClick()
        composeRule.onNodeWithTag("screen_reader").assertIsDisplayed()
        composeRule.onNodeWithText("Manga #42 • Chapter #1").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertDoesNotExist()

        composeRule.onNodeWithTag("nav_back_button").performClick()
        composeRule.onNodeWithTag("screen_manga_detail").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_back_button").performClick()
        composeRule.onNodeWithTag("screen_home").assertIsDisplayed()
        composeRule.onNodeWithTag("mangaflow_bottom_bar").assertIsDisplayed()
    }
}
