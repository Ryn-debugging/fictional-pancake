package com.mangaflow.app.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mangaflow.app.core.designsystem.theme.PokachiDockBottom
import com.mangaflow.app.core.designsystem.theme.PokachiDockGlass
import com.mangaflow.app.core.designsystem.theme.PokachiGlassBorder
import com.mangaflow.app.core.designsystem.theme.PokachiGlassRim
import com.mangaflow.app.core.designsystem.theme.PokachiOnPeriwinkle
import com.mangaflow.app.core.designsystem.theme.PokachiOnSilver
import com.mangaflow.app.core.designsystem.theme.PokachiPeriwinkle
import com.mangaflow.app.core.designsystem.theme.PokachiPlatinumSilver
import com.mangaflow.app.core.designsystem.theme.PokachiSilverSoft
import com.mangaflow.app.core.designsystem.theme.PokachiSpecularRim
import com.mangaflow.app.presentation.navigation.TopLevelDestination

/**
 * Reusable Pokachi "Dark Grey & Silver Frosted Glass" UI Foundation (FigCraft TJ4-SXJ-323).
 *
 * Engineered for smooth 60fps on mid-range Android devices (API 26–35):
 * uses lightweight static vertical gradients + 1dp translucent rims instead of expensive
 * real-time RenderEffect/Modifier.blur inside scrolling lists.
 */

enum class PokachiPillStyle {
    PRIMARY_SILVER,
    SECONDARY_GLASS,
    SOFT_TINT,
    UPDATE_PERIWINKLE
}

/**
 * Pokachi orbital 'P' + 4-point sparkle brand emblem drawn natively via Compose Canvas
 * in Platinum Silver (#E2E6EE) with zero bitmap overhead.
 */
@Composable
fun PokachiLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    val cutoutColor = MaterialTheme.colorScheme.background
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.08f

        // Subtle orbital ring
        drawArc(
            color = tint.copy(alpha = 0.58f),
            startAngle = 155f,
            sweepAngle = 295f,
            useCenter = false,
            style = Stroke(width = strokeWidth * 0.72f, cap = StrokeCap.Round)
        )

        // Stylized 'P' glyph
        val pPath = Path().apply {
            moveTo(w * 0.34f, h * 0.24f)
            lineTo(w * 0.55f, h * 0.24f)
            cubicTo(w * 0.71f, h * 0.24f, w * 0.74f, h * 0.54f, w * 0.55f, h * 0.54f)
            lineTo(w * 0.43f, h * 0.54f)
            lineTo(w * 0.43f, h * 0.78f)
            lineTo(w * 0.34f, h * 0.78f)
            close()
        }
        drawPath(path = pPath, color = tint)

        // Inner cutout for 'P' bowl
        drawCircle(
            color = cutoutColor,
            radius = w * 0.085f,
            center = Offset(w * 0.52f, h * 0.39f)
        )

        // 4-point Platinum Silver sparkle at top-right
        val sx = w * 0.76f
        val sy = h * 0.22f
        val rOuter = w * 0.12f
        val rInner = w * 0.036f
        val sparkle = Path().apply {
            moveTo(sx, sy - rOuter)
            lineTo(sx + rInner, sy - rInner)
            lineTo(sx + rOuter, sy)
            lineTo(sx + rInner, sy + rInner)
            lineTo(sx, sy + rOuter)
            lineTo(sx - rInner, sy + rInner)
            lineTo(sx - rOuter, sy)
            lineTo(sx - rInner, sy - rInner)
            close()
        }
        drawPath(path = sparkle, color = tint)
    }
}

/**
 * Lightweight Dark Grey & Silver Frosted Glass container used across all 8 Pokachi screens
 * (Home cards, Settings cards, Extensions cards, Detail synopsis/chapters, Reader HUD).
 */
@Composable
fun PokachiGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    accentBorder: Boolean = false,
    elevatedDock: Boolean = false,
    showSpecularRim: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val topColor = when {
        isDark && elevatedDock -> PokachiDockGlass.copy(alpha = 0.88f)
        isDark -> Color(0xD91F232A)
        elevatedDock -> Color(0xF5FFFFFF)
        else -> Color(0xF2FFFFFF)
    }
    val bottomColor = when {
        isDark && elevatedDock -> PokachiDockBottom.copy(alpha = 0.94f)
        isDark -> Color(0xD615181E)
        elevatedDock -> Color(0xF0EDF1F6)
        else -> Color(0xEBEDF1F6)
    }
    val borderColor = when {
        accentBorder && isDark -> PokachiGlassRim
        accentBorder -> MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
        isDark -> PokachiGlassBorder
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(BorderStroke(1.dp, borderColor), shape)
    ) {
        if (showSpecularRim && isDark) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(1.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, PokachiSpecularRim, Color.Transparent)
                        )
                    )
            )
        }
        content()
    }
}

/**
 * Circular frosted glass icon button (36dp) matching FigCraft top bars on Home, Library, Detail & Source Catalog.
 */
@Composable
fun PokachiGlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    highlighted: Boolean = false,
    tint: Color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgColor = when {
        highlighted && isDark -> PokachiSilverSoft
        highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        isDark -> Color(0xC415181E)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val borderColor = when {
        highlighted && isDark -> PokachiGlassRim
        highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        isDark -> PokachiGlassBorder
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Reusable Pokachi Glass Filter / Format / Genre Pill Chip (r=15dp).
 */
@Composable
fun PokachiGlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgColor = when {
        selected -> MaterialTheme.colorScheme.primary
        isDark -> Color(0xC415181E)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fgColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        isDark -> PokachiGlassBorder
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(15.dp))
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Reusable Pokachi Pill Action Button used for Resume, Details, + Import, + Repo, Browse, Update, Continue, Export/Restore.
 */
@Composable
fun PokachiPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: PokachiPillStyle = PokachiPillStyle.PRIMARY_SILVER,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgColor = when (style) {
        PokachiPillStyle.PRIMARY_SILVER -> if (isDark) PokachiPlatinumSilver else MaterialTheme.colorScheme.primary
        PokachiPillStyle.SECONDARY_GLASS -> if (isDark) Color(0xE622262E) else MaterialTheme.colorScheme.surfaceContainer
        PokachiPillStyle.SOFT_TINT -> if (isDark) PokachiSilverSoft else MaterialTheme.colorScheme.primaryContainer
        PokachiPillStyle.UPDATE_PERIWINKLE -> PokachiPeriwinkle
    }.let { if (enabled) it else it.copy(alpha = 0.45f) }

    val fgColor = when (style) {
        PokachiPillStyle.PRIMARY_SILVER -> if (isDark) PokachiOnSilver else MaterialTheme.colorScheme.onPrimary
        PokachiPillStyle.SECONDARY_GLASS -> MaterialTheme.colorScheme.onSurface
        PokachiPillStyle.SOFT_TINT -> MaterialTheme.colorScheme.primary
        PokachiPillStyle.UPDATE_PERIWINKLE -> PokachiOnPeriwinkle
    }.let { if (enabled) it else it.copy(alpha = 0.55f) }

    val border = when (style) {
        PokachiPillStyle.SECONDARY_GLASS -> BorderStroke(
            1.dp,
            if (isDark) PokachiGlassRim else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
        )
        PokachiPillStyle.SOFT_TINT -> BorderStroke(
            1.dp,
            if (isDark) PokachiGlassRim else MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
        )
        else -> null
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
        contentColor = fgColor,
        border = border,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact frosted status/version badge (e.g. "Ongoing", "Pokachi 1.5", "Trusted").
 */
@Composable
fun PokachiGlassBadge(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgColor = when {
        highlighted && isDark -> PokachiSilverSoft
        highlighted -> MaterialTheme.colorScheme.primaryContainer
        isDark -> Color(0xCC15181E)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val fgColor = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val borderColor = if (highlighted) {
        if (isDark) PokachiGlassRim else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    } else {
        if (isDark) PokachiGlassBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Full-width segmented pill selector used for Settings Appearance Theme (Dark / Light / System)
 * and Extensions 3-Tab Switcher (Installed / Available / Repos).
 */
@Composable
fun PokachiSegmentedRow(
    items: List<Triple<String, Boolean, String>>, // (label, selected, testTag)
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, (label, isSelected, tag) ->
            val bg = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isDark -> Color(0xFF22262E)
                else -> MaterialTheme.colorScheme.surfaceContainer
            }
            val fg = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            val borderColor = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isDark -> PokachiGlassBorder
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(bg)
                    .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(18.dp))
                    .semantics { selected = isSelected }
                    .clickable(role = Role.Tab) { onSelectIndex(index) }
                    .testTag(tag),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Floating Frosted Glass 4-Tab Bottom Navigation Pill (FigCraft TJ4-SXJ-323).
 * Preserves [testTag]("mangaflow_bottom_bar") and per-destination testTags for 100% UI test compatibility.
 */
@Composable
fun PokachiFloatingBottomNavBar(
    destinations: List<TopLevelDestination>,
    currentDestination: TopLevelDestination?,
    onNavigateToDestination: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val dockShape = RoundedCornerShape(34.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mangaflow_bottom_bar"),
            shape = dockShape,
            color = Color.Transparent,
            shadowElevation = if (isDark) 10.dp else 6.dp
        ) {
            PokachiGlassSurface(
                shape = dockShape,
                accentBorder = true,
                elevatedDock = true,
                showSpecularRim = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    destinations.forEach { destination ->
                        val isSelected = currentDestination == destination
                        val label = stringResource(destination.labelRes)
                        val activeColor = MaterialTheme.colorScheme.primary
                        val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
                        val activePillBg = if (isDark) {
                            Brush.verticalGradient(
                                listOf(PokachiPlatinumSilver.copy(alpha = 0.18f), PokachiPlatinumSilver.copy(alpha = 0.06f))
                            )
                        } else {
                            Brush.verticalGradient(
                                listOf(activeColor.copy(alpha = 0.15f), activeColor.copy(alpha = 0.05f))
                            )
                        }
                        val activeBorder = if (isSelected) {
                            BorderStroke(1.dp, if (isDark) PokachiGlassRim else activeColor.copy(alpha = 0.30f))
                        } else {
                            null
                        }
                        val interactionSource = remember { MutableInteractionSource() }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(27.dp))
                                .then(
                                    if (isSelected) {
                                        Modifier
                                            .background(activePillBg)
                                            .border(activeBorder!!, RoundedCornerShape(27.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .semantics { selected = isSelected }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { onNavigateToDestination(destination) }
                                )
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                                .testTag(destination.testTag),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isSelected) {
                                    destination.selectedIcon
                                } else {
                                    destination.unselectedIcon
                                },
                                contentDescription = label,
                                tint = if (isSelected) activeColor else inactiveColor,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) activeColor else inactiveColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isSelected) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(width = 16.dp, height = 2.5.dp)
                                        .clip(CircleShape)
                                        .background(activeColor)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
