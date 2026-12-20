# evilo Shared UI Components (`design-h5/index.html` & `evilo-app`)

`design-h5/index.html` is the live visual reference for all reusable components in `evilo-app` (without full business pages or routing).

## 1. Buttons & Segmented Controls
- **Hierarchy**: Primary (`primary` / `onPrimary`), Tonal (`secondaryContainer` / `onSecondaryContainer`), Outlined (`outline` stroke), Text, Destructive (`errorContainer` / `onErrorContainer`), and `48dp` rounded-square IconButton (`16dp` radius).
- **Segmented Controls**: Pill-shaped single-choice rows (`SingleChoiceSegmentedButtonRow`) with `secondaryContainer` active fill and `40–48dp` touch targets.

## 2. MD3 Expressive Sliders & Color Sliders (`AppearanceColorPicker.kt`, `ReaderProgressScrubber.kt`, `AnimeStreamPlayer.kt`)
- **Geometry**: Thick rounded pill track (`16–20dp` tall, pill outer ends, `4dp` inner corners facing the thumb), separated from the handle by a `6dp` gap on each side.
- **Vertical pill thumb**: `4dp × 32–34dp` at rest, smoothly morphing to `2.5dp × 38dp` on press/drag (`220ms` `EviloMotion.componentSpec()`).
- **Color gradient sliders (HSV)**: Render the live Hue / Saturation / Brightness gradient inside the split MD3 pill track with a subtle `1dp` `outlineVariant` stroke so white/black endpoints remain legible in both Light and Dark modes.
- **Live value feedback**: Highlighted value pill or floating thumb tooltip that scales/fades smoothly during drag and never jumps frames.

## 3. Dialogs & Modal Bottom Sheets (`PluginDialogs.kt`, `EviloSheetAppearance.kt`)
- **Dialogs (`AlertDialog`)**: `28dp` corner radius, `surfaceContainerHigh` container, `24%` scrim, scrollable body, explicit Cancel / Confirm actions, smooth enter & exit scale+fade (`0.94 -> 1.0`).
- **Modal Bottom Sheets**: `28dp` top corners, `EviloSheetAppearance` (`94%` container, `24%` scrim, `18%` drag-handle highlight), bound to `400ms` `EviloMotion.SheetScheme`. Supports swipe/drag down to dismiss with smooth follow-through.

## 4. Pull-to-Refresh & Loading Indicators (`EviloLoadState.kt`, `EviloAsyncImage.kt`)
- **Expressive indeterminate indicator**: Smooth morphing/rotating pill-stroke indicator with stable localized label (`Loading content…`), minimum `400ms` presentation to prevent flicker.
- **Determinate cover progress ring**: `4dp` round-ended stroke with centered tabular percentage (`0%–100%`) over a subtle shimmer placeholder.
- **Pull-to-Refresh**: Mounted only during active gesture or refresh; never shown simultaneously with center or footer loaders.

## 5. Long-Press Tooltips (`EviloEllipsisText`, `EviloFullTextTooltip`)
- Ellipsized titles, authors, and setting descriptions reveal their complete text on press-and-hold (or accessibility action) inside a translucent `EviloGlassSurface` floating tooltip anchored above the trigger.
- No modal scrim and no Close button for pointer holds — releasing the pointer dismisses the tooltip with its retained exit animation (`180ms` fade + `0.96` scale).

## 6. Search Field & Colorful History Capsules (`EviloComponents.kt`, `EviloSearchHistoryChips.kt`)
- Neutral pill search bar (`surface` mixed 45% toward `surfaceContainerLow`, subtle outline, `48dp` height).
- Borderless colorful `CircleShape` history capsules (deterministic subdued pastel/dark container + readable ink even under Monochrome), with separate pick and close tap targets.

## 7. Settings Groups & Switches (`EviloSettingsGroup`, `SettingsScreen.kt`)
- `24dp` rounded `Surface` with `1dp` `outlineVariant` border, `primary` group heading, leading rounded outline icon, title + single-line ellipsized description, and trailing MD3 `Switch` (sole toggle target) or chevron.
- Settings home places **Appearance** first (`Appearance -> Browse -> Plugins -> Images -> Security`).

## 8. Floating Navigation Capsule & Anchored Glass Popover (`PluginNavigation.kt`, `EviloNavigationGlass.kt`)
- `68dp` tall, `34dp` ends, `8dp` shell padding, `4dp` gaps, `52dp` slots with circular selection, `0.5 × 24dp` hairline divider separating scrollable root tabs from the two fixed end controls (`More`, `MediaKind`).
- The selection stretches by up to 30% as it slides between tabs over `300ms`. Icons shrink on press and spring back on release. The selected icon lifts by `1dp`.
- The anchored glass popover (`224dp` wide, `26dp` radius) scales from the active trigger's center with isolated shadow padding to avoid rectangular shadow clipping.

## 9. Work Cards: Cover Grid & Coverless Dynamic-Tag Rows (`MediaCatalogCard.kt`)
- **Cover Grid / Compact List**: `4:5` portrait covers (`16:9` for video) with `16dp` radius; unpainted centered 2-line title + 1-line author below.
- **Coverless Row** (`evilo.catalog.coverless = "true"`): Full-width `24dp` rounded row card with left-aligned `titleMedium` title, dynamic `FlowRow` metadata/author/stat/tag pills, and optional 2-line summary preview.

## 10. Media-Type Reader & Video Player Primitives (`AnimeStreamPlayer.kt`, `ReaderScreen.kt`)
- **Anime/Video Player**: Edge-to-edge `16:9` top video stage with custom auto-hiding overlay (Back, title, stream switcher, settings, play/pause, ±10s seek, MD3 video scrubber with buffered track, mute, fullscreen toggle), followed by an Episodes (`选集`) grid and conditional Comments (`评论`) tab when declared by the plugin.
- **Novel Reader**: Typography-first bar (chapter title, page + percentage, MD3 progress slider, quick chapter/typography controls) — no manga thumbnails or "区块" labels.
- **Manga Reader**: Thumbnail strip (portrait) + `ReaderProgressScrubber` with floating page preview popup.

## 11. Status Badges, Filter Chips, Empty/Retry States & Floating Toast
- Semantic status badges (`installed` green, `primary`, `neutral`, `tertiary`, `error`), MD3 `FilterChip` with animated leading check, centered borderless `EviloEmptyState` / `EviloRetryState` (`<= 480dp`), and single `5s` floating `EviloToast` (`<= 480dp`).
