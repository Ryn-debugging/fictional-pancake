package com.mangaflow.app.presentation.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.designsystem.component.FoundationDestinationScaffold

@Composable
fun HomeScreen(
    onOpenLibrary: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    FoundationDestinationScaffold(
        title = stringResource(R.string.nav_home),
        subtitle = stringResource(R.string.home_foundation_subtitle),
        icon = Icons.Outlined.Home,
        screenTestTag = "screen_home",
        modifier = modifier
    ) {
        Spacer(modifier = Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(
                onClick = onOpenLibrary,
                modifier = Modifier.testTag("home_open_library_button")
            ) {
                Text(text = stringResource(R.string.home_browse_library))
            }
            OutlinedButton(
                onClick = onOpenHistory,
                modifier = Modifier.testTag("home_open_history_button")
            ) {
                Text(text = stringResource(R.string.home_open_history))
            }
        }
    }
}
