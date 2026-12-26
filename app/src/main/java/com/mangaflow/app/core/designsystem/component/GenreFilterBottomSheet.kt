package com.mangaflow.app.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.core.designsystem.theme.PokachiGlassBorder
import com.mangaflow.app.core.designsystem.theme.PokachiGlassRim
import com.mangaflow.app.core.designsystem.theme.PokachiOnSilver
import com.mangaflow.app.core.designsystem.theme.PokachiPlatinumSilver
import com.mangaflow.app.domain.source.GenreOption
import com.mangaflow.app.domain.source.SourceFilterMetadata
import com.mangaflow.app.domain.source.StatusOption

/**
 * Default curated genre/status metadata used in global Search when no single remote source
 * provides a narrower filter list.
 */
object PokachiDefaultFilterMetadata {
    val DEFAULT_GENRES: List<GenreOption> = listOf(
        "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror",
        "Isekai", "Mystery", "Psychological", "Romance", "Sci-Fi",
        "Slice of Life", "Supernatural", "Thriller"
    ).map { GenreOption(id = it, name = it, supportsExclude = true) }

    val DEFAULT_STATUSES: List<StatusOption> = listOf(
        StatusOption("ongoing", "Ongoing"),
        StatusOption("completed", "Completed"),
        StatusOption("hiatus", "Hiatus")
    )

    val DEFAULT = SourceFilterMetadata(
        genres = DEFAULT_GENRES,
        statuses = DEFAULT_STATUSES,
        supportsGenreExclude = true
    )
}

/**
 * Modal Frosted Glass Bottom Sheet matching FigCraft 03 — Search & Genre Filter (Pokachi).
 *
 * Strictly uses local draft state: toggling genre or status chips triggers ZERO requests
 * until the user taps "Apply Filters" (single-batch execution).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenreFilterBottomSheet(
    metadata: SourceFilterMetadata,
    initialIncludedGenres: Set<String>,
    initialExcludedGenres: Set<String>,
    initialStatusName: String?,
    onApply: (includedGenres: Set<String>, excludedGenres: Set<String>, statusName: String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = if (isDark) Color(0xFF1E222A) else MaterialTheme.colorScheme.surface,
        scrimColor = Color(0xA6000000),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(if (isDark) PokachiGlassRim else Color.Transparent)
                )
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 40.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(if (isDark) PokachiGlassRim else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                )
            }
        },
        modifier = modifier.testTag("genre_filter_bottom_sheet")
    ) {
        GenreFilterSheetContent(
            metadata = metadata,
            initialIncludedGenres = initialIncludedGenres,
            initialExcludedGenres = initialExcludedGenres,
            initialStatusName = initialStatusName,
            onApply = { inc, exc, status ->
                onApply(inc, exc, status)
                onDismiss()
            }
        )
    }
}

/**
 * Reusable inner content of [GenreFilterBottomSheet] with strictly local draft state.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreFilterSheetContent(
    metadata: SourceFilterMetadata,
    initialIncludedGenres: Set<String>,
    initialExcludedGenres: Set<String>,
    initialStatusName: String?,
    onApply: (includedGenres: Set<String>, excludedGenres: Set<String>, statusName: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var draftIncluded by remember(initialIncludedGenres) { mutableStateOf(initialIncludedGenres) }
    var draftExcluded by remember(initialExcludedGenres) { mutableStateOf(initialExcludedGenres) }
    var draftStatus by remember(initialStatusName) { mutableStateOf(initialStatusName) }

    val draftCount = draftIncluded.size + draftExcluded.size + if (!draftStatus.isNullOrBlank()) 1 else 0

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 18.dp)
            .testTag("genre_filter_sheet_content"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row: Title + Reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Filter by Genre & Tags",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (metadata.supportsGenreExclude) {
                    Text(
                        text = "Tap once to include, twice to exclude",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            TextButton(
                onClick = {
                    draftIncluded = emptySet()
                    draftExcluded = emptySet()
                    draftStatus = null
                },
                modifier = Modifier.testTag("genre_filter_reset_button")
            ) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (metadata.genres.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Genre (Multiple Selection)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        metadata.genres.forEach { genre ->
                            val isIncluded = draftIncluded.any { it.equals(genre.name, ignoreCase = true) }
                            val isExcluded = draftExcluded.any { it.equals(genre.name, ignoreCase = true) }
                            val canExclude = genre.supportsExclude || metadata.supportsGenreExclude

                            GenreTriStateChip(
                                label = genre.name,
                                isIncluded = isIncluded,
                                isExcluded = isExcluded,
                                isDark = isDark,
                                onClick = {
                                    when {
                                        isIncluded && canExclude -> {
                                            draftIncluded = draftIncluded.filterNot {
                                                it.equals(genre.name, ignoreCase = true)
                                            }.toSet()
                                            draftExcluded = draftExcluded + genre.name
                                        }
                                        isIncluded -> {
                                            draftIncluded = draftIncluded.filterNot {
                                                it.equals(genre.name, ignoreCase = true)
                                            }.toSet()
                                        }
                                        isExcluded -> {
                                            draftExcluded = draftExcluded.filterNot {
                                                it.equals(genre.name, ignoreCase = true)
                                            }.toSet()
                                        }
                                        else -> {
                                            draftIncluded = draftIncluded + genre.name
                                        }
                                    }
                                },
                                modifier = Modifier.testTag(
                                    "genre_chip_${genre.name.lowercase().replace(" ", "_")}"
                                )
                            )
                        }
                    }
                }
            }

            if (metadata.statuses.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Publication Status",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        metadata.statuses.forEach { status ->
                            val isSelected = draftStatus.equals(status.name, ignoreCase = true) ||
                                draftStatus.equals(status.id, ignoreCase = true)
                            PokachiGlassChip(
                                label = status.name,
                                selected = isSelected,
                                onClick = {
                                    draftStatus = if (isSelected) null else status.name
                                },
                                modifier = Modifier.testTag(
                                    "status_filter_chip_${status.name.lowercase().replace(" ", "_")}"
                                )
                            )
                        }
                    }
                }
            }
        }

        // Single-batch Apply Filters primary Platinum Silver pill
        PokachiPillButton(
            text = if (draftCount > 0) "Apply Filters ($draftCount)" else "Apply Filters",
            onClick = { onApply(draftIncluded, draftExcluded, draftStatus) },
            style = PokachiPillStyle.PRIMARY_SILVER,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 13.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("genre_filter_apply_button")
        )
    }
}

@Composable
private fun GenreTriStateChip(
    label: String,
    isIncluded: Boolean,
    isExcluded: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isIncluded -> if (isDark) PokachiPlatinumSilver else MaterialTheme.colorScheme.primary
        isExcluded -> Color(0x33EF5350)
        isDark -> Color(0xC415181E)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fgColor = when {
        isIncluded -> if (isDark) PokachiOnSilver else MaterialTheme.colorScheme.onPrimary
        isExcluded -> Color(0xFFFF8A80)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = when {
        isIncluded -> if (isDark) PokachiPlatinumSilver else MaterialTheme.colorScheme.primary
        isExcluded -> Color(0x99EF5350)
        isDark -> PokachiGlassBorder
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(15.dp))
            .semantics { selected = isIncluded || isExcluded }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (isIncluded) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Included",
                tint = fgColor,
                modifier = Modifier.size(13.dp)
            )
        } else if (isExcluded) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Excluded",
                tint = fgColor,
                modifier = Modifier.size(13.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isIncluded || isExcluded) FontWeight.Bold else FontWeight.Medium,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
