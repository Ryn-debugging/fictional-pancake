package com.mangaflow.app.presentation.library

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.designsystem.component.FoundationDestinationScaffold

@Composable
fun LibraryScreen(
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    FoundationDestinationScaffold(
        title = stringResource(R.string.nav_library),
        subtitle = stringResource(R.string.library_foundation_subtitle),
        icon = Icons.AutoMirrored.Outlined.LibraryBooks,
        screenTestTag = "screen_library",
        modifier = modifier
    ) {
        Spacer(modifier = Modifier.height(20.dp))
        FilledTonalButton(
            onClick = onOpenSearch,
            modifier = Modifier.testTag("library_open_search_button")
        ) {
            Text(text = stringResource(R.string.library_open_search))
        }
    }
}
