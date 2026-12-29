/* ==========================================================================
   evilo Color Engine — Exact port of EviloPalette.kt & EviloTheme.kt
   13 portable presets + Custom 3-seed RGB, independent Light & Dark schemes,
   Explicit cobalt-slate Default roles; other color presets retain the 3.5% neutral
   tint and 20-step WCAG >= 4.5:1 solver.
   ========================================================================== */

export const BASE_LIGHT = {
  primary: '#0E7471', onPrimary: '#FFFFFF',
  primaryContainer: '#DCF2EF', onPrimaryContainer: '#155452',
  secondary: '#4B6462', onSecondary: '#FFFFFF',
  secondaryContainer: '#DFECE9', onSecondaryContainer: '#2A433F',
  tertiary: '#795A30', onTertiary: '#FFFFFF',
  tertiaryContainer: '#F7DEB2', onTertiaryContainer: '#48330F',
  background: '#E7F0EE', onBackground: '#192522',
  surface: '#FFFFFF', onSurface: '#192522',
  surfaceVariant: '#DCE7E4', onSurfaceVariant: '#51625C',
  surfaceContainerLowest: '#FFFFFF', surfaceContainerLow: '#F1F6F5',
  surfaceContainer: '#E9F0EE', surfaceContainerHigh: '#E0E9E6',
  surfaceContainerHighest: '#D5E1DD',
  surfaceBright: '#FFFFFF', surfaceDim: '#D5E1DD', surfaceTint: '#0E7471',
  outline: '#74847D', outlineVariant: '#AABCB5',
  inverseSurface: '#293632', inverseOnSurface: '#F0F5F3', inversePrimary: '#7FD1CA',
  error: '#BA1A1A', onError: '#FFFFFF',
  errorContainer: '#FFDAD6', onErrorContainer: '#410002', scrim: '#000000',
};

export const BASE_DARK = {
  primary: '#7FD1CA', onPrimary: '#0B3A38',
  primaryContainer: '#1B4341', onPrimaryContainer: '#C5EFEA',
  secondary: '#B4CDC4', onSecondary: '#20352E',
  secondaryContainer: '#374B43', onSecondaryContainer: '#D6E7E3',
  tertiary: '#E8C188', onTertiary: '#432C0B',
  tertiaryContainer: '#5D431F', onTertiaryContainer: '#F7DEB2',
  background: '#0F1615', onBackground: '#E1ECE7',
  surface: '#151E1C', onSurface: '#E1ECE7',
  surfaceVariant: '#2A3C36', onSurfaceVariant: '#B6C8BF',
  surfaceContainerLowest: '#0B110F', surfaceContainerLow: '#19231F',
  surfaceContainer: '#1E2924', surfaceContainerHigh: '#28342E',
  surfaceContainerHighest: '#334039',
  surfaceBright: '#334039', surfaceDim: '#0F1615', surfaceTint: '#7FD1CA',
  outline: '#7F9288', outlineVariant: '#344A40',
  inverseSurface: '#E1ECE7', inverseOnSurface: '#293632', inversePrimary: '#0E7471',
  error: '#FFB4AB', onError: '#690005',
  errorContainer: '#93000A', onErrorContainer: '#FFDAD6', scrim: '#000000',
};

// The historical monochrome ID selects Default and keeps its curated cobalt-slate roles.
const DEFAULT_LIGHT = {
  ...BASE_LIGHT,
  primary: '#2957D2', onPrimary: '#FFFFFF',
  primaryContainer: '#DCE6FF', onPrimaryContainer: '#123280',
  secondary: '#52607A', onSecondary: '#FFFFFF',
  secondaryContainer: '#E1E7F3', onSecondaryContainer: '#23304A',
  tertiary: '#805A1E', onTertiary: '#FFFFFF',
  tertiaryContainer: '#F5E7CC', onTertiaryContainer: '#4B3308',
  background: '#E8EDF5', onBackground: '#182030',
  surface: '#FFFFFF', onSurface: '#182030',
  surfaceVariant: '#DCE3F0', onSurfaceVariant: '#56627A',
  surfaceContainerLowest: '#FFFFFF', surfaceContainerLow: '#F4F7FC',
  surfaceContainer: '#ECF0F8', surfaceContainerHigh: '#E2E8F3',
  surfaceContainerHighest: '#D7DFEE',
  surfaceBright: '#FFFFFF', surfaceDim: '#D7DFEE', surfaceTint: '#2957D2',
  outline: '#7B879E', outlineVariant: '#A9B4C7',
  inverseSurface: '#242D40', inverseOnSurface: '#EDF1F9', inversePrimary: '#6D9BFF',
  error: '#B8282C', onError: '#FFFFFF',
  errorContainer: '#FDE4E4', onErrorContainer: '#5C1013', scrim: '#000000',
};

const DEFAULT_DARK = {
  ...BASE_DARK,
  primary: '#85ACFF', onPrimary: '#081D4D',
  primaryContainer: '#1B356B', onPrimaryContainer: '#DAE6FF',
  secondary: '#9FB1CE', onSecondary: '#1B273D',
  secondaryContainer: '#242F45', onSecondaryContainer: '#DCE5F5',
  tertiary: '#E5BE78', onTertiary: '#412D08',
  tertiaryContainer: '#4B3814', onTertiaryContainer: '#FAEBCD',
  background: '#0E131E', onBackground: '#E8EEF8',
  surface: '#171E2E', onSurface: '#E8EEF8',
  surfaceVariant: '#273248', onSurfaceVariant: '#9AA7BF',
  surfaceContainerLowest: '#0B0F18', surfaceContainerLow: '#1B2335',
  surfaceContainer: '#212B40', surfaceContainerHigh: '#29354E',
  surfaceContainerHighest: '#32405C',
  surfaceBright: '#32405C', surfaceDim: '#0E131E', surfaceTint: '#85ACFF',
  outline: '#6B7A96', outlineVariant: '#364561',
  inverseSurface: '#E8EEF8', inverseOnSurface: '#182030', inversePrimary: '#2B5CE6',
  error: '#FF8A8E', onError: '#540B10',
  errorContainer: '#69151B', onErrorContainer: '#FFDAD9', scrim: '#000000',
};

export const PALETTE_PRESETS = [
  { id: 'monochrome', zh: '钴蓝雾灰', en: 'Cobalt slate', seeds: [0x2957D2, 0x52607A, 0x805A1E] },
  { id: 'teal', zh: '青绿', en: 'Teal', seeds: [0x0E7471, 0x4B6462, 0x795A30], curated: true },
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
