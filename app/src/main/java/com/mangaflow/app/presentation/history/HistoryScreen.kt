package com.mangaflow.app.presentation.history

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mangaflow.app.R
import com.mangaflow.app.core.designsystem.component.FoundationDestinationScaffold

@Composable
fun HistoryScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    FoundationDestinationScaffold(
        title = stringResource(R.string.nav_history),
        subtitle = stringResource(R.string.history_foundation_subtitle),
        icon = Icons.Outlined.History,
        screenTestTag = "screen_history",
        onNavigateBack = onNavigateBack,
        modifier = modifier
    )
}
