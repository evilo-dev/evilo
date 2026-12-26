/* ==========================================================================
   evilo Color Engine — Exact port of EviloPalette.kt & EviloTheme.kt
   13 portable presets + Custom 3-seed RGB, independent Light & Dark schemes,
   Explicit blue-gray Default roles; other color presets retain the 3.5% neutral
   tint and 20-step WCAG >= 4.5:1 solver.
   ========================================================================== */

export const BASE_LIGHT = {
  primary: '#006A6B', onPrimary: '#FFFFFF',
  primaryContainer: '#B5F0EC', onPrimaryContainer: '#003E3F',
  secondary: '#4B6462', onSecondary: '#FFFFFF',
  secondaryContainer: '#D6E7E3', onSecondaryContainer: '#233B37',
  tertiary: '#795A30', onTertiary: '#FFFFFF',
  tertiaryContainer: '#F7DEB2', onTertiaryContainer: '#48330F',
  background: '#F7FAF9', onBackground: '#192522',
  surface: '#FFFFFF', onSurface: '#192522',
  surfaceVariant: '#E2EAE7', onSurfaceVariant: '#51625C',
  surfaceContainerLowest: '#FFFFFF', surfaceContainerLow: '#F0F5F3',
  surfaceContainer: '#E9F0EE', surfaceContainerHigh: '#E2EAE7',
  surfaceContainerHighest: '#DCE4E1',
  surfaceBright: '#FFFFFF', surfaceDim: '#DCE4E1', surfaceTint: '#006A6B',
  outline: '#74847D', outlineVariant: '#D6DFD9',
  inverseSurface: '#293632', inverseOnSurface: '#F0F5F3', inversePrimary: '#78D6CF',
  error: '#BA1A1A', onError: '#FFFFFF',
  errorContainer: '#FFDAD6', onErrorContainer: '#410002', scrim: '#000000',
};

export const BASE_DARK = {
  primary: '#78D6CF', onPrimary: '#003735',
  primaryContainer: '#00514E', onPrimaryContainer: '#A4F0E9',
  secondary: '#B4CDC4', onSecondary: '#20352E',
  secondaryContainer: '#374B43', onSecondaryContainer: '#D6E7E3',
  tertiary: '#E8C188', onTertiary: '#432C0B',
  tertiaryContainer: '#5D431F', onTertiaryContainer: '#F7DEB2',
  background: '#101716', onBackground: '#E1ECE7',
  surface: '#131B19', onSurface: '#E1ECE7',
  surfaceVariant: '#344A40', onSurfaceVariant: '#B6C8BF',
  surfaceContainerLowest: '#0C1210', surfaceContainerLow: '#19231F',
  surfaceContainer: '#1E2924', surfaceContainerHigh: '#28342E',
  surfaceContainerHighest: '#334039',
  surfaceBright: '#334039', surfaceDim: '#101716', surfaceTint: '#78D6CF',
  outline: '#7F9288', outlineVariant: '#344A40',
  inverseSurface: '#E1ECE7', inverseOnSurface: '#293632', inversePrimary: '#006A6B',
  error: '#FFB4AB', onError: '#690005',
  errorContainer: '#93000A', onErrorContainer: '#FFDAD6', scrim: '#000000',
};

// The historical monochrome ID selects Default. Copies retain baseline error and scrim roles.
const DEFAULT_LIGHT = {
  ...BASE_LIGHT,
  primary: '#3E5F8A', onPrimary: '#FFFFFF',
  primaryContainer: '#DBE7FB', onPrimaryContainer: '#1C3555',
  secondary: '#546377', onSecondary: '#FFFFFF',
  secondaryContainer: '#DFE6F1', onSecondaryContainer: '#2A3546',
  tertiary: '#6B5C78', onTertiary: '#FFFFFF',
  tertiaryContainer: '#EBDDFA', onTertiaryContainer: '#3E2E4B',
  background: '#F4F6FA', onBackground: '#202833',
  surface: '#FBFCFF', onSurface: '#202833',
  surfaceVariant: '#E2E8F0', onSurfaceVariant: '#5B6574',
  surfaceContainerLowest: '#FFFFFF', surfaceContainerLow: '#EEF2F8',
  surfaceContainer: '#E8EDF4', surfaceContainerHigh: '#E2E8F0',
  surfaceContainerHighest: '#DCE3EC',
  surfaceBright: '#FBFCFF', surfaceDim: '#D4DDE8', surfaceTint: '#3E5F8A',
  outline: '#768294', outlineVariant: '#D0D8E4',
  inverseSurface: '#2C3441', inverseOnSurface: '#EFF3FA', inversePrimary: '#B2C7E6',
};

const DEFAULT_DARK = {
  ...BASE_DARK,
  primary: '#B2C7E6', onPrimary: '#19304C',
  primaryContainer: '#2C4565', onPrimaryContainer: '#D8E6FF',
  secondary: '#BFC8D7', onSecondary: '#293343',
  secondaryContainer: '#3D4655', onSecondaryContainer: '#DFE5F0',
  tertiary: '#D1BEDC', onTertiary: '#3A2C44',
  tertiaryContainer: '#51435B', onTertiaryContainer: '#EEDFF6',
  background: '#11151C', onBackground: '#E2E8F2',
  surface: '#171C24', onSurface: '#E2E8F2',
  surfaceVariant: '#2A3240', onSurfaceVariant: '#B2BDCC',
  surfaceContainerLowest: '#0D1117', surfaceContainerLow: '#1D232E',
  surfaceContainer: '#232A36', surfaceContainerHigh: '#2A3240',
  surfaceContainerHighest: '#333C4B',
  surfaceBright: '#333C4B', surfaceDim: '#11151C', surfaceTint: '#B2C7E6',
  outline: '#8492A6', outlineVariant: '#3A4658',
  inverseSurface: '#E2E8F2', inverseOnSurface: '#26313F', inversePrimary: '#3E5F8A',
};

export const PALETTE_PRESETS = [
  { id: 'monochrome', zh: '默认', en: 'Default', seeds: [0x3E5F8A, 0x546377, 0x6B5C78] },
  { id: 'teal', zh: '青绿', en: 'Teal', seeds: [0x006A6B, 0x4B6462, 0x795A30], curated: true },
  { id: 'green_apple', zh: '青苹果', en: 'Green Apple', seeds: [0x386A20, 0x53643D, 0x166B70] },
  { id: 'lavender', zh: '薰衣草', en: 'Lavender', seeds: [0x6750A4, 0x775582, 0x9A405D] },
  { id: 'midnight_dusk', zh: '午夜暮色', en: 'Midnight Dusk', seeds: [0x475D92, 0x5D537B, 0x98516F] },
  { id: 'ocean', zh: '海洋', en: 'Ocean', seeds: [0x00639A, 0x006D77, 0x7650A0] },
  { id: 'rose', zh: '玫瑰', en: 'Rose', seeds: [0xA33362, 0x80536D, 0x8D571D] },
  { id: 'sunset', zh: '日落', en: 'Sunset', seeds: [0xA94322, 0x96536D, 0x775B00] },
  { id: 'forest', zh: '森林', en: 'Forest', seeds: [0x236847, 0x486B32, 0x90602E] },
  { id: 'amber', zh: '琥珀', en: 'Amber', seeds: [0x895200, 0x6B6428, 0x9A453C] },
  { id: 'arctic', zh: '极地', en: 'Arctic', seeds: [0x006A79, 0x44618C, 0x6C569A] },
  { id: 'plum', zh: '梅紫', en: 'Plum', seeds: [0x853D89, 0x9A445A, 0x4F648E] },
  { id: 'sand', zh: '暖沙', en: 'Sand', seeds: [0x806044, 0x686438, 0x356D70] },
];

export const DEFAULT_CUSTOM_SEEDS = [0x006A6B, 0x4B6462, 0x795A30];

export function intToRgb(value) {
  return [(value >> 16) & 0xff, (value >> 8) & 0xff, value & 0xff];
}

export function hexToRgb(hex) {
  const clean = hex.replace('#', '');
  return [
    parseInt(clean.slice(0, 2), 16),
    parseInt(clean.slice(2, 4), 16),
    parseInt(clean.slice(4, 6), 16),
  ];
}

export function rgbToHex([r, g, b]) {
  const clamp = (v) => Math.max(0, Math.min(255, Math.round(v)));
  return '#' + [r, g, b].map((c) => clamp(c).toString(16).padStart(2, '0')).join('').toUpperCase();
}

function lerpRgb(a, b, t) {
  return [
    a[0] + (b[0] - a[0]) * t,
    a[1] + (b[1] - a[1]) * t,
    a[2] + (b[2] - a[2]) * t,
  ];
}

function channelLuminance(c) {
  const s = c / 255;
  return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
}

export function relativeLuminance(rgb) {
  return 0.2126 * channelLuminance(rgb[0]) + 0.7152 * channelLuminance(rgb[1]) + 0.0722 * channelLuminance(rgb[2]);
}

export function contrastRatio(a, b) {
  const la = relativeLuminance(a);
  const lb = relativeLuminance(b);
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

export function themeForeground(rgb) {
  const white = [255, 255, 255];
  const black = [0, 0, 0];
  return contrastRatio(rgb, white) >= contrastRatio(rgb, black) ? '#FFFFFF' : '#000000';
}

function presetNeutralScheme(base, dark, achromatic, seedInt) {
  const tint = intToRgb(seedInt);
  const ratio = achromatic ? 0 : 0.035;
  const neutral = (tone) => rgbToHex(lerpRgb([tone * 255, tone * 255, tone * 255], tint, ratio));
  const bg = neutral(dark ? 0.06 : 0.98);
  const surf = neutral(dark ? 0.08 : 1.0);
  const lowest = neutral(dark ? 0.04 : 1.0);
  const low = neutral(dark ? 0.10 : 0.96);
  const container = neutral(dark ? 0.13 : 0.93);
  const high = neutral(dark ? 0.17 : 0.90);
  const highest = neutral(dark ? 0.21 : 0.87);
  const onSurface = neutral(dark ? 0.92 : 0.12);
  const onVariant = neutral(dark ? 0.77 : 0.34);
  return {
    ...base,
    background: bg, onBackground: onSurface,
    surface: surf, onSurface,
    surfaceVariant: high, onSurfaceVariant: onVariant,
    surfaceContainerLowest: lowest, surfaceContainerLow: low,
    surfaceContainer: container, surfaceContainerHigh: high, surfaceContainerHighest: highest,
    outline: neutral(dark ? 0.58 : 0.46),
    outlineVariant: neutral(dark ? 0.28 : 0.83),
    inverseSurface: neutral(dark ? 0.92 : 0.18),
    inverseOnSurface: neutral(dark ? 0.18 : 0.96),
  };
}

function themeAccent(seedInt, dark, base) {
  const seed = intToRgb(seedInt);
  const fg = dark ? [0, 0, 0] : [255, 255, 255];
  const target = dark ? [255, 255, 255] : [0, 0, 0];
  const surfaces = [
    base.background, base.surface, base.surfaceContainerLowest,
    base.surfaceContainerLow, base.surfaceContainer,
    base.surfaceContainerHigh, base.surfaceContainerHighest,
  ].map(hexToRgb);
  let result = seed;
  for (let step = 0; step <= 20; step++) {
    result = lerpRgb(seed, target, step / 20);
    if (contrastRatio(result, fg) >= 4.5 && surfaces.every((s) => contrastRatio(result, s) >= 4.5)) break;
  }
  return result;
}

export function computeEviloScheme(paletteId, dark, customSeeds = DEFAULT_CUSTOM_SEEDS) {
  const fallback = dark ? BASE_DARK : BASE_LIGHT;
  if (paletteId === 'monochrome' || paletteId === 'black' || paletteId === 'white') {
    return { ...(dark ? DEFAULT_DARK : DEFAULT_LIGHT) };
  }
  if (paletteId === 'teal') return { ...fallback };
  const preset = PALETTE_PRESETS.find((p) => p.id === paletteId);
  // Unknown IDs retain their legacy fallback; Default no longer uses the seed generator.
  const seeds = paletteId === 'custom' ? customSeeds : (preset ? preset.seeds : [0x505050, 0x5E5E5E, 0x666666]);
  const achromatic = Boolean(preset && preset.achromatic);
  const base = paletteId === 'custom'
    ? { ...fallback }
    : presetNeutralScheme(fallback, dark, achromatic, seeds[0]);
  const containerRgb = (seedInt) => lerpRgb(dark ? [0, 0, 0] : [255, 255, 255], intToRgb(seedInt), dark ? 0.32 : 0.20);
  const primary = themeAccent(seeds[0], dark, base);
  const secondary = themeAccent(seeds[1], dark, base);
  const tertiary = themeAccent(seeds[2], dark, base);
  const primaryContainer = containerRgb(seeds[0]);
  const secondaryContainer = containerRgb(seeds[1]);
  const tertiaryContainer = containerRgb(seeds[2]);
  const inversePrimary = themeAccent(seeds[0], !dark, dark ? BASE_LIGHT : BASE_DARK);
  return {
    ...base,
    primary: rgbToHex(primary), onPrimary: themeForeground(primary),
    primaryContainer: rgbToHex(primaryContainer), onPrimaryContainer: themeForeground(primaryContainer),
    secondary: rgbToHex(secondary), onSecondary: themeForeground(secondary),
    secondaryContainer: rgbToHex(secondaryContainer), onSecondaryContainer: themeForeground(secondaryContainer),
    tertiary: rgbToHex(tertiary), onTertiary: themeForeground(tertiary),
    tertiaryContainer: rgbToHex(tertiaryContainer), onTertiaryContainer: themeForeground(tertiaryContainer),
    surfaceBright: dark ? base.surfaceContainerHighest : base.surface,
    surfaceDim: dark ? base.background : base.surfaceContainerHighest,
    surfaceTint: rgbToHex(primary),
    inversePrimary: rgbToHex(inversePrimary),
  };
}

export const SCHEME_TO_CSS_VAR = {
  primary: '--ev-primary', onPrimary: '--ev-on-primary',
  primaryContainer: '--ev-primary-container', onPrimaryContainer: '--ev-on-primary-container',
  secondary: '--ev-secondary', onSecondary: '--ev-on-secondary',
  secondaryContainer: '--ev-secondary-container', onSecondaryContainer: '--ev-on-secondary-container',
  tertiary: '--ev-tertiary', onTertiary: '--ev-on-tertiary',
  tertiaryContainer: '--ev-tertiary-container', onTertiaryContainer: '--ev-on-tertiary-container',
  background: '--ev-background', onBackground: '--ev-on-background',
  surface: '--ev-surface', onSurface: '--ev-on-surface',
  surfaceVariant: '--ev-surface-variant', onSurfaceVariant: '--ev-on-surface-variant',
  surfaceContainerLowest: '--ev-surface-container-lowest',
  surfaceContainerLow: '--ev-surface-container-low',
  surfaceContainer: '--ev-surface-container',
  surfaceContainerHigh: '--ev-surface-container-high',
  surfaceContainerHighest: '--ev-surface-container-highest',
  surfaceBright: '--ev-surface-bright', surfaceDim: '--ev-surface-dim', surfaceTint: '--ev-surface-tint',
  outline: '--ev-outline', outlineVariant: '--ev-outline-variant',
  inverseSurface: '--ev-inverse-surface', inverseOnSurface: '--ev-inverse-on-surface',
  inversePrimary: '--ev-inverse-primary',
  error: '--ev-error', onError: '--ev-on-error',
  errorContainer: '--ev-error-container', onErrorContainer: '--ev-on-error-container',
  scrim: '--ev-scrim',
};

export function applySchemeToRoot(scheme) {
  const root = document.documentElement;
  Object.entries(SCHEME_TO_CSS_VAR).forEach(([key, cssVar]) => {
    if (scheme[key]) root.style.setProperty(cssVar, scheme[key]);
  });
}

export const TYPE_SCALE = [
  { role: 'displayLarge', size: 40, lh: 48, zh: 'evilo 设计系统', en: 'evilo Design System' },
  { role: 'displayMedium', size: 34, lh: 42, zh: '跨端统一规范', en: 'Cross-Platform Standard' },
  { role: 'displaySmall', size: 30, lh: 38, zh: 'Material Design 3', en: 'Material Design 3' },
  { role: 'headlineLarge', size: 28, lh: 36, zh: '主题与色彩引擎', en: 'Theme & Color Engine' },
  { role: 'headlineMedium', size: 24, lh: 32, zh: '圆角与表面层级', en: 'Geometry & Surfaces' },
  { role: 'headlineSmall', size: 22, lh: 30, zh: 'KPI 数值与分组标题', en: 'KPI & Section Heading' },
  { role: 'titleLarge', size: 20, lh: 28, zh: '应用栏主标题 · AppBar', en: 'AppBar Title' },
  { role: 'titleMedium', size: 16, lh: 24, zh: '卡片与日期分组标题', en: 'Card & Date Heading' },
  { role: 'titleSmall', size: 14, lh: 20, zh: '条目主标题 · List Row', en: 'List Item Title' },
  { role: 'bodyLarge', size: 16, lh: 26, zh: '阅读正文：行高宽松，支持系统字号缩放，零合成粗斜。', en: 'Reader body text with generous leading and zero synthetic weight.' },
  { role: 'bodyMedium', size: 14, lh: 22, zh: '常规正文：说明文案、弹窗内容与作品简介。', en: 'Standard body copy for descriptions, dialogs, and summaries.' },
  { role: 'bodySmall', size: 12, lh: 18, zh: '辅助说明：作者、时间戳、版本号与副标题。', en: 'Secondary captions for authors, timestamps, and subtitles.' },
  { role: 'labelLarge', size: 14, lh: 20, zh: '操作按钮与分段控件', en: 'Buttons & Segmented Controls' },
  { role: 'labelMedium', size: 12, lh: 16, zh: '状态徽章与导航辅助标签', en: 'Status Badges & Metadata' },
  { role: 'labelSmall', size: 11, lh: 16, zh: '紧凑标签与页码角标', en: 'Compact Pills & Counters' },
];
