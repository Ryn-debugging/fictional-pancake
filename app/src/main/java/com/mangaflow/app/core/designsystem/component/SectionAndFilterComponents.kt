package com.mangaflow.app.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.domain.model.CollectionStats
import com.mangaflow.app.domain.model.ReadingStatus

/**
 * Reusable section header with optional glass count pill and trailing silver action label.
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
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                color = MaterialTheme.colorScheme.onBackground
            )
            if (badgeCount != null) {
                PokachiGlassBadge(
                    text = badgeCount.toString(),
                    highlighted = true
                )
            }
        }

        if (actionLabel != null && onActionClick != null) {
            Text(
                text = "$actionLabel ›",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onActionClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Horizontally scrollable glass filter bar supporting All, Favorites, and [ReadingStatus] filters.
 * Uses [PokachiGlassChip] while preserving all legacy filter_chip_* testTags and selected semantics.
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
            PokachiGlassChip(
                label = "All",
                selected = allSelected,
                onClick = onSelectAll,
                leadingIcon = if (allSelected) Icons.Filled.Check else null,
                modifier = Modifier.testTag("filter_chip_all")
            )
        }

        if (showFavoritesChip) {
            item {
                PokachiGlassChip(
                    label = "Favorites",
                    selected = onlyFavorites,
                    onClick = onToggleFavorites,
                    leadingIcon = Icons.Filled.Favorite,
                    modifier = Modifier.testTag("filter_chip_favorites")
                )
            }
        }

        items(ReadingStatus.entries) { status ->
            val selected = selectedStatus == status
            PokachiGlassChip(
                label = status.displayName,
                selected = selected,
                onClick = { onSelectStatus(status) },
                modifier = Modifier.testTag("filter_chip_${status.name.lowercase()}")
            )
        }
    }
}

/**
 * Responsive 3-column frosted glass collection statistics strip for the Home dashboard.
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
    PokachiGlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
