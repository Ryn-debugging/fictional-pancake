package com.mangaflow.app.extension

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.extension.AvailableExtension
import com.mangaflow.app.domain.extension.ExtensionRepo
import com.mangaflow.app.domain.extension.ExtensionTrustState
import com.mangaflow.app.domain.extension.InstalledExtension
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.extensions.ExtensionsScreen
import com.mangaflow.app.presentation.extensions.ExtensionsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ExtensionsScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Installed and Available tabs, Trust warning dialog, Manage Repos dialog, language filter, NSFW and Safe Mode toggles work`() {
        val untrustedExt = InstalledExtension(
            pkgName = "eu.kanade.tachiyomi.extension.en.sample",
            name = "Sample Ext",
            lang = "en",
            versionName = "1.4.2",
            versionCode = 12L,
            libVersion = 1.4,
            isNsfw = false,
            signatureHash = "ab12cd34ef56",
            trustState = ExtensionTrustState.UNTRUSTED
        )
        val availEn = AvailableExtension(
            pkgName = "eu.kanade.tachiyomi.extension.en.alpha",
            name = "Alpha EN",
            apkName = "alpha.apk",
            lang = "en",
            versionName = "1.4.0",
            versionCode = 1L,
            isNsfw = false,
            repoBaseUrl = "https://repo.example.org",
            apkUrl = "https://repo.example.org/apk/alpha.apk",
            iconUrl = "https://repo.example.org/icon/alpha.png"
        )
        val availId = AvailableExtension(
            pkgName = "eu.kanade.tachiyomi.extension.id.beta",
            name = "Beta ID",
            apkName = "beta.apk",
            lang = "id",
            versionName = "1.4.0",
            versionCode = 1L,
            isNsfw = false,
            repoBaseUrl = "https://repo.example.org",
            apkUrl = "https://repo.example.org/apk/beta.apk",
            iconUrl = "https://repo.example.org/icon/beta.png"
        )

        var state by mutableStateOf(
            ExtensionsUiState(
                installed = listOf(untrustedExt),
                available = listOf(availEn, availId),
                availableLanguages = listOf("en", "id"),
                repos = listOf(ExtensionRepo(baseUrl = "https://repo.example.org", name = "My Repo")),
                safeModeEnabled = false,
                showNsfw = false
            )
        )
        var trustedPkg: String? = null
        var addedRepoUrl: String? = null
        var selectedLangSeen: String? = null

        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ExtensionsScreen(
                    uiState = state,
                    onNavigateBack = {},
                    onRefresh = {},
                    onSearchQueryChange = { q -> state = state.copy(searchQuery = q) },
                    onSelectLanguage = { lang ->
                        selectedLangSeen = lang
                        state = state.copy(selectedLanguage = lang)
                    },
                    onToggleSafeMode = { enabled -> state = state.copy(safeModeEnabled = enabled) },
                    onToggleShowNsfw = { enabled -> state = state.copy(showNsfw = enabled) },
                    onTrustExtension = { pkg, _ -> trustedPkg = pkg },
                    onRevokeTrust = {},
                    onToggleExtensionEnabled = { _, _ -> },
                    onInstallExtension = {},
                    onUninstallExtension = {},
                    onAddRepo = { url, cb ->
                        addedRepoUrl = url
                        cb(AppResult.Success(ExtensionRepo(baseUrl = url, name = "Added")))
                    },
                    onRemoveRepo = {},
                    onBrowseSource = {},
                    onDismissStatusMessage = {}
                )
            }
        }

        // 1. Default toggles: Safe Mode OFF, NSFW OFF
        composeRule.onNodeWithTag("extensions_safe_mode_switch").assertIsOff()
        composeRule.onNodeWithTag("extensions_nsfw_switch").assertIsOff()

        // Toggle Safe Mode ON and NSFW ON
        composeRule.onNodeWithTag("extensions_safe_mode_switch").performClick()
        composeRule.onNodeWithTag("extensions_safe_mode_switch").assertIsOn()
        composeRule.onNodeWithTag("extensions_nsfw_switch").performClick()
        composeRule.onNodeWithTag("extensions_nsfw_switch").assertIsOn()

        // 2. Installed tab -> click Trust -> Trust warning dialog shows SHA-256 & same-process warning
        composeRule.onNodeWithTag("installed_ext_trust_button_${untrustedExt.pkgName}").performClick()
        composeRule.onNodeWithTag("trust_warning_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("ab12cd34ef56").assertIsDisplayed()
        composeRule.onNodeWithTag("trust_dialog_confirm_button").performClick()
        assertEquals(untrustedExt.pkgName, trustedPkg)

        // 3. Switch to Available tab -> filter by language chip
        composeRule.onNodeWithTag("extensions_tab_available").performClick()
        composeRule.onNodeWithTag("available_ext_card_${availEn.pkgName}").assertIsDisplayed()
        composeRule.onNodeWithTag("extensions_lang_chip_id").performClick()
        assertEquals("id", selectedLangSeen)

        // 4. Open Manage Repos dialog -> enter HTTPS URL -> submit
        composeRule.onNodeWithTag("extensions_manage_repos_button").performClick()
        composeRule.onNodeWithTag("manage_repos_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("repo_dialog_url_input")
            .performTextInput("https://custom.example.org/index.min.json")
        composeRule.onNodeWithTag("repo_dialog_add_button").performClick()
        assertTrue(addedRepoUrl == "https://custom.example.org/index.min.json")
        composeRule.onNodeWithTag("repo_dialog_close_button").performClick()
    }

    @Test
    fun `Available tab shows empty state with Refresh button when repos exist but index is empty`() {
        var refreshCount = 0
        composeRule.setContent {
            MangaFlowTheme(themeMode = ThemeMode.DARK) {
                ExtensionsScreen(
                    uiState = ExtensionsUiState(
                        repos = listOf(ExtensionRepo(baseUrl = "https://repo.example.org", name = "My Repo")),
                        available = emptyList(),
                        isRefreshing = false
                    ),
                    onNavigateBack = {},
                    onRefresh = { refreshCount++ },
                    onSearchQueryChange = {},
                    onSelectLanguage = {},
                    onToggleSafeMode = {},
                    onToggleShowNsfw = {},
                    onTrustExtension = { _, _ -> },
                    onRevokeTrust = {},
                    onToggleExtensionEnabled = { _, _ -> },
                    onInstallExtension = {},
                    onUninstallExtension = {},
                    onAddRepo = { _, _ -> },
                    onRemoveRepo = {},
                    onBrowseSource = {},
                    onDismissStatusMessage = {}
                )
            }
        }

        composeRule.onNodeWithTag("extensions_tab_available").performClick()
        composeRule.onNodeWithText("Belum ada ekstensi dari repositori ini.").assertIsDisplayed()
        composeRule.onNodeWithTag("extensions_empty_refresh_button").performScrollTo().performClick()
        assertEquals(1, refreshCount)
    }
}
