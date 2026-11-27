package com.mangaflow.app.presentation.detail

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.designsystem.component.FoundationDestinationScaffold

@Composable
fun MangaDetailScreen(
    mangaId: Long,
    onNavigateBack: () -> Unit,
    onOpenChapter: (mangaId: Long, chapterId: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    FoundationDestinationScaffold(
        title = stringResource(R.string.nav_manga_detail),
        subtitle = stringResource(R.string.detail_foundation_subtitle),
        icon = Icons.AutoMirrored.Outlined.MenuBook,
        screenTestTag = "screen_manga_detail",
        onNavigateBack = onNavigateBack,
        modifier = modifier
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Manga ID: $mangaId",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(16.dp))
        FilledTonalButton(
            onClick = { onOpenChapter(mangaId, 1L) },
            modifier = Modifier.testTag("detail_open_reader_button")
        ) {
            Text(text = stringResource(R.string.detail_open_reader_preview))
        }
    }
}
