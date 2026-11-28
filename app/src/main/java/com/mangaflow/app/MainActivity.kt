package com.mangaflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.di.AppViewModelProvider
import com.mangaflow.app.presentation.MainViewModel
import com.mangaflow.app.presentation.MangaFlowApp

/**
 * Single-Activity Compose host kept intentionally lean per architecture rules.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val mainViewModel: MainViewModel = viewModel(factory = AppViewModelProvider.Factory)
            val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()
            val readerPreferences by mainViewModel.readerPreferences.collectAsStateWithLifecycle()
            val isPreviewShowcase by mainViewModel.isPreviewShowcaseEnabled.collectAsStateWithLifecycle()

            MangaFlowTheme(themeMode = themeMode) {
                MangaFlowApp(
                    currentThemeMode = themeMode,
                    onSelectThemeMode = mainViewModel::setThemeMode,
                    readerPreferences = readerPreferences,
                    onSelectReaderMode = mainViewModel::setDefaultReaderMode,
                    onSelectReadingDirection = mainViewModel::setReadingDirection,
                    onSelectReaderBackground = mainViewModel::setReaderBackground,
                    onUpdateReaderPreferences = mainViewModel::setReaderPreferences,
                    isPreviewShowcaseEnabled = isPreviewShowcase,
                    onTogglePreviewShowcase = mainViewModel::setPreviewShowcaseEnabled
                )
            }
        }
    }
}
