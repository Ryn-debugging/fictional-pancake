package com.mangaflow.app.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mangaflow.app.domain.model.CollectionStats
import com.mangaflow.app.domain.model.ReadingStatus

/**
 * Reusable section header with optional count pill and trailing action button.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    badgeCount: Int? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (badgeCount != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Text(
                        text = badgeCount.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }

        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(text = actionLabel)
            }
        }
    }
}

/**
 * Horizontally scrollable filter bar supporting All, Favorites, and [ReadingStatus] filters.
 */
@Composable
fun StatusFilterChipRow(
    selectedStatus: ReadingStatus?,
    onlyFavorites: Boolean,
    onSelectAll: () -> Unit,
    onToggleFavorites: () -> Unit,
    onSelectStatus: (ReadingStatus) -> Unit,
    modifier: Modifier = Modifier,
    showFavoritesChip: Boolean = true
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            val allSelected = selectedStatus == null && !onlyFavorites
            FilterChip(
                selected = allSelected,
                onClick = onSelectAll,
                label = { Text(text = "All") },
                leadingIcon = if (allSelected) {
                    {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.testTag("filter_chip_all")
            )
        }

        if (showFavoritesChip) {
            item {
                FilterChip(
                    selected = onlyFavorites,
                    onClick = onToggleFavorites,
                    label = { Text(text = "Favorites") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("filter_chip_favorites")
                )
            }
        }

        items(ReadingStatus.entries) { status ->
            val selected = selectedStatus == status
            FilterChip(
                selected = selected,
                onClick = { onSelectStatus(status) },
                label = { Text(text = status.displayName) },
                modifier = Modifier.testTag("filter_chip_${status.name.lowercase()}")
            )
        }
    }
}

/**
 * Responsive 3-column collection statistics strip for the Home dashboard.
 */
@Composable
fun CollectionStatsRow(
    stats: CollectionStats,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("collection_stats_row"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatTile(
            value = stats.totalTitles.toString(),
            label = "Titles",
            modifier = Modifier.weight(1f)
        )
        StatTile(
            value = stats.inProgressCount.toString(),
            label = "Reading",
            modifier = Modifier.weight(1f)
        )
        StatTile(
            value = stats.totalChaptersRead.toString(),
            label = "Ch. Read",
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
