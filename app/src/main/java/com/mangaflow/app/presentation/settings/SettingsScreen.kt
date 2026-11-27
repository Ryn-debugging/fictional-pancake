package com.mangaflow.app.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.designsystem.component.FoundationDestinationScaffold
import com.mangaflow.app.domain.model.ThemeMode

@Composable
fun SettingsScreen(
    currentThemeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    FoundationDestinationScaffold(
        title = stringResource(R.string.nav_settings),
        subtitle = stringResource(R.string.settings_foundation_subtitle),
        icon = Icons.Outlined.Settings,
        screenTestTag = "screen_settings",
        modifier = modifier
    ) {
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.settings_theme_section_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeModeOptionChip(
                label = stringResource(R.string.theme_mode_dark),
                selected = currentThemeMode == ThemeMode.DARK,
                testTag = "theme_chip_dark",
                onClick = { onSelectThemeMode(ThemeMode.DARK) }
            )
            ThemeModeOptionChip(
                label = stringResource(R.string.theme_mode_light),
                selected = currentThemeMode == ThemeMode.LIGHT,
                testTag = "theme_chip_light",
                onClick = { onSelectThemeMode(ThemeMode.LIGHT) }
            )
            ThemeModeOptionChip(
                label = stringResource(R.string.theme_mode_system),
                selected = currentThemeMode == ThemeMode.SYSTEM,
                testTag = "theme_chip_system",
                onClick = { onSelectThemeMode(ThemeMode.SYSTEM) }
            )
        }
    }
}

@Composable
private fun ThemeModeOptionChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label) },
        modifier = Modifier.testTag(testTag)
    )
}
