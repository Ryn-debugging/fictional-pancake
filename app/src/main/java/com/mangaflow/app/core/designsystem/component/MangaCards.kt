package com.mangaflow.app.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.core.designsystem.theme.PokachiGlassBorder
import com.mangaflow.app.core.designsystem.theme.PokachiGlassRim
import com.mangaflow.app.core.designsystem.theme.PokachiOnSilver
import com.mangaflow.app.core.designsystem.theme.PokachiPlatinumSilver
import com.mangaflow.app.domain.model.MangaItem

/**
 * Compact 3-column-ready portrait manga grid card matching FigCraft Pokachi (01 Home & 02 Library).
 * Features full-bleed cover (r=16dp), translucent glass rim, unread/favorite/selection overlays,
 * slim silver progress bar directly under the cover, and crisp title + chapter subtitle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaGridCard(
    manga: MangaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val coverShape = RoundedCornerShape(16.dp)
    val coverBorder = when {
        isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isDark -> BorderStroke(1.dp, PokachiGlassBorder)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("manga_grid_card_${manga.id}"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(coverShape)
                .border(coverBorder, coverShape)
        ) {
            MangaCoverArt(
                title = manga.title,
                paletteIndex = manga.coverPaletteIndex,
                coverUri = manga.coverUri,
                formatLabel = manga.formatLabel,
                shape = coverShape,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle bottom vignette for cover depth
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0x880E1014))
                        )
                    )
            )

            // Top-start compact status dot pill
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xC215181E))
                    .border(BorderStroke(0.75.dp, PokachiGlassBorder), CircleShape)
                    .padding(horizontal = 5.dp, vertical = 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(manga.status.accentColor())
                )
            }

            // Top-end overlays: selection checkbox OR unread silver badge + favorite indicator
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelectionMode) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xE615181E)
                    ) {
                        Icon(
                            imageVector = if (isSelected) {
                                Icons.Filled.CheckCircle
                            } else {
                                Icons.Outlined.RadioButtonUnchecked
                            },
                            contentDescription = if (isSelected) "Selected" else "Not selected",
                            tint = if (isSelected) {
                                PokachiPlatinumSilver
                            } else {
                                Color(0xFF98A0AD)
                            },
                            modifier = Modifier
                                .padding(2.dp)
                                .size(18.dp)
                        )
                    }
                } else {
                    if (manga.isFavorite) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xCC15181E)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = "Favorite",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(12.dp)
                            )
                        }
                    }

                    if (manga.unreadChapters > 0) {
                        Surface(
                            shape = CircleShape,
                            color = if (isDark) PokachiPlatinumSilver else MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = manga.unreadChapters.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (isDark) PokachiOnSilver else MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        // Slim Silver progress bar directly below cover (FigCraft 02 Library & 01 Home)
        ReadingProgressBar(
            progress = manga.overallProgressFraction,
            trackHeight = 3.dp,
            accentColor = MaterialTheme.colorScheme.primary
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = manga.title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Ch. ${manga.readChapters}/${manga.totalChapters}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact Frosted Glass horizontal row card for Home Recently Added, Library list mode, and Search results.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaListRowCard(
    manga: MangaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false
) {
    val cardShape = RoundedCornerShape(18.dp)
    PokachiGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("manga_list_card_${manga.id}"),
        shape = cardShape,
        accentBorder = isSelected
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MangaCoverArt(
                title = manga.title,
                paletteIndex = manga.coverPaletteIndex,
                coverUri = manga.coverUri,
                formatLabel = null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(2f / 3f)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = manga.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ReadingStatusBadge(status = manga.status)
                        if (manga.isFavorite) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = "Favorite",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (isSelectionMode) {
                            Icon(
                                imageVector = if (isSelected) {
                                    Icons.Filled.CheckCircle
                                } else {
                                    Icons.Outlined.RadioButtonUnchecked
                                },
                                contentDescription = if (isSelected) "Selected" else "Not selected",
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Text(
                    text = buildString {
                        append(manga.author)
                        if (manga.categories.isNotEmpty()) {
                            append(" • ")
                            append(manga.categories.first())
                        }
                        append(" • Ch. ${manga.readChapters}/${manga.totalChapters}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                ReadingProgressBar(
                    progress = manga.overallProgressFraction,
                    trackHeight = 3.5.dp
                )
            }
        }
    }
}

/**
 * Full-bleed editorial Frosted Glass Hero Card matching FigCraft 01 — Home (Pokachi).
 * Displays atmospheric cover backdrop, status pill, title, chapter subtitle, slim silver progress bar,
 * and dual pill CTAs ("Resume" in Platinum Silver + "Details" in Secondary Glass).
 */
@Composable
fun ContinueReadingHeroCard(
    manga: MangaItem,
    onResumeReading: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val heroShape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(heroShape)
            .background(Color(0xFF15181E))
            .border(BorderStroke(1.dp, PokachiGlassRim), heroShape)
            .clickable(onClick = onOpenDetails)
            .testTag("continue_reading_hero_card")
    ) {
        // Atmospheric full-bleed cover art backdrop
        MangaCoverArt(
            title = manga.title,
            paletteIndex = manga.coverPaletteIndex,
            coverUri = manga.coverUri,
            formatLabel = null,
            shape = heroShape,
            modifier = Modifier
                .matchParentSize()
                .alpha(0.32f)
        )

        // Deep charcoal editorial scrim for crisp readability
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xB8181B22),
                            Color(0xDC12151B),
                            Color(0xF50E1014)
                        )
                    )
                )
        )

        // Subtle top specular glass highlight
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .height(1.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0x55FFFFFF), Color.Transparent)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PokachiGlassBadge(
                            text = manga.status.displayName,
                            highlighted = true
                        )
                        Text(
                            text = "CONTINUE READING",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = Color(0xFF98A0AD),
                            maxLines = 1
                        )
                    }

                    Text(
                        text = manga.title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = Color(0xFFF2F4F8),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = "${manga.activeChapterTitle ?: "Chapter ${manga.activeChapterId}"} • Page ${manga.currentPage}/${manga.totalPages}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB3BAC6),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    ReadingProgressBar(
                        progress = manga.activeChapterProgressFraction,
                        trackHeight = 4.dp,
                        accentColor = PokachiPlatinumSilver,
                        trackColor = Color(0x33FFFFFF)
                    )
                }

                // Crisp right-side framed cover poster
                Box(
                    modifier = Modifier
                        .width(74.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(BorderStroke(1.dp, PokachiGlassRim), RoundedCornerShape(12.dp))
                ) {
                    MangaCoverArt(
                        title = manga.title,
                        paletteIndex = manga.coverPaletteIndex,
                        coverUri = manga.coverUri,
                        formatLabel = manga.formatLabel,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PokachiPillButton(
                    text = "Resume",
                    onClick = onResumeReading,
                    style = PokachiPillStyle.PRIMARY_SILVER,
                    leadingIcon = Icons.Filled.PlayArrow,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1.25f)
                        .testTag("hero_resume_button")
                )
                PokachiPillButton(
                    text = "Details",
                    onClick = onOpenDetails,
                    style = PokachiPillStyle.SECONDARY_GLASS,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("hero_details_button")
                )
            }
        }
    }
}
