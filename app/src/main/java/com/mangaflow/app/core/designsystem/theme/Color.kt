package com.mangaflow.app.core.designsystem.theme

import androidx.compose.ui.graphics.Color

// Pokachi "Dark Grey & Silver Frosted Glass" Palette (FigCraft TJ4-SXJ-323 — zero gold)
val PokachiObsidian = Color(0xFF0E1014)
val PokachiCanvasTop = Color(0xFF121418)
val PokachiCanvasBottom = Color(0xFF0A0C0F)
val PokachiSlateGlass = Color(0xFF1B1E24)
val PokachiSubtleGlass = Color(0xFF15181E)
val PokachiDockGlass = Color(0xFF242830)
val PokachiDockBottom = Color(0xFF13161C)

val PokachiPlatinumSilver = Color(0xFFE2E6EE)
val PokachiOnSilver = Color(0xFF0F1115)
val PokachiSilverSoft = Color(0x22E2E6EE)
val PokachiSilverGlow = Color(0x36E2E6EE)
val PokachiSilverContainer = Color(0xFF2B303A)
val PokachiOnSilverContainer = Color(0xFFF2F4F8)

val PokachiPeriwinkle = Color(0xFFB6C5FA)
val PokachiOnPeriwinkle = Color(0xFF11131A)
val PokachiPeriwinkleContainer = Color(0xFF26304A)
val PokachiOnPeriwinkleContainer = Color(0xFFE2E8FF)

val PokachiCoolMist = Color(0xFFF2F4F8)
val PokachiSlateMuted = Color(0xFF98A0AD)
val PokachiSlateDim = Color(0xFF666E7C)
val PokachiGlassBorder = Color(0x1AFFFFFF)
val PokachiGlassRim = Color(0x30FFFFFF)
val PokachiSpecularRim = Color(0x66FFFFFF)

// Legacy token aliases mapped to Pokachi Silver Glass palette for zero-breakage compatibility
val ObsidianBackground = PokachiObsidian
val ObsidianSurface = PokachiCanvasTop
val ObsidianSurfaceContainer = PokachiSlateGlass
val ObsidianSurfaceVariant = PokachiDockGlass
val OnObsidian = PokachiCoolMist
val OnObsidianMuted = PokachiSlateMuted
val ObsidianOutline = Color(0xFF343A46)

val FlowCyanDark = PokachiPlatinumSilver
val OnFlowCyanDark = PokachiOnSilver
val FlowCyanContainerDark = PokachiSilverContainer
val OnFlowCyanContainerDark = PokachiOnSilverContainer

val SlateBlueDark = PokachiPeriwinkle
val OnSlateBlueDark = PokachiOnPeriwinkle
val SlateBlueContainerDark = PokachiPeriwinkleContainer
val OnSlateBlueContainerDark = PokachiOnPeriwinkleContainer

val BookmarkCoralDark = Color(0xFFC5CEDE)
val OnBookmarkCoralDark = Color(0xFF151922)
val BookmarkCoralContainerDark = Color(0xFF2B313E)
val OnBookmarkCoralContainerDark = Color(0xFFEAEEF6)

// Cool Editorial Light Mode Companion (consistent monochrome silver-slate, zero gold)
val PaperBackground = Color(0xFFF6F8FB)
val PaperSurface = Color(0xFFFFFFFF)
val PaperSurfaceContainer = Color(0xFFEDF1F6)
val PaperSurfaceVariant = Color(0xFFE1E6EE)
val OnPaper = Color(0xFF11141A)
val OnPaperMuted = Color(0xFF545D6B)
val PaperOutline = Color(0xFF7D8796)

val FlowCyanLight = Color(0xFF2D3442)
val OnFlowCyanLight = Color(0xFFFFFFFF)
val FlowCyanContainerLight = Color(0xFFE2E7F0)
val OnFlowCyanContainerLight = Color(0xFF11151E)

val SlateBlueLight = Color(0xFF425482)
val OnSlateBlueLight = Color(0xFFFFFFFF)
val SlateBlueContainerLight = Color(0xFFDCE4FF)
val OnSlateBlueContainerLight = Color(0xFF0E1B3B)

val BookmarkCoralLight = Color(0xFF495366)
val OnBookmarkCoralLight = Color(0xFFFFFFFF)
val BookmarkCoralContainerLight = Color(0xFFE1E6F0)
val OnBookmarkCoralContainerLight = Color(0xFF141820)

// Semantic ReadingStatus Accent Tones
val StatusReadingAccent = PokachiPlatinumSilver
val StatusCompletedAccent = Color(0xFF7ED6B2)
val StatusOnHoldAccent = Color(0xFFC7CEDB)
val StatusPlanAccent = PokachiPeriwinkle

// Cool Monochrome & Slate Editorial Cover Art Gradient Palettes
val CoverGradients: List<Pair<Color, Color>> = listOf(
    Color(0xFF2B303A) to Color(0xFF13161C),
    Color(0xFF2F2B3E) to Color(0xFF15141C),
    Color(0xFF253430) to Color(0xFF121A19),
    Color(0xFF2C313C) to Color(0xFF14171D),
    Color(0xFF272E40) to Color(0xFF12151F),
    Color(0xFF332D3B) to Color(0xFF15131B)
)

