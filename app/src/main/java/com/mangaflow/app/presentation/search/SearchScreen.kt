package com.mangaflow.app.presentation.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mangaflow.app.R
import com.mangaflow.app.core.designsystem.component.FoundationDestinationScaffold

@Composable
fun SearchScreen(
    modifier: Modifier = Modifier
) {
    FoundationDestinationScaffold(
        title = stringResource(R.string.nav_search),
        subtitle = stringResource(R.string.search_foundation_subtitle),
        icon = Icons.Outlined.Search,
        screenTestTag = "screen_search",
        modifier = modifier
    )
}
