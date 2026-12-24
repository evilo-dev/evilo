/* ==========================================================================
   evilo Component Reference Catalog
   Pure cross-platform visual & component primitives for KMP (Android, iOS,
   Desktop, Web). Does NOT implement business application pages or routes.
   ========================================================================== */

export const NAV_VIEWS = [
  { id: 'foundations', group: 'system', icon: 'Palette', zh: '主题、色彩与排版', en: 'Theme, Colors & Type', groupZh: '设计基础', groupEn: 'Foundations' },
  { id: 'motion', group: 'system', icon: 'Refresh', zh: '动效与过渡', en: 'Motion & Transitions', groupZh: '设计基础', groupEn: 'Foundations' },
  { id: 'actions-inputs', group: 'components', icon: 'Tune', zh: '操作与输入', en: 'Actions & Inputs', groupZh: '共享组件', groupEn: 'Components' },
  { id: 'navigation-surfaces', group: 'components', icon: 'Browse', zh: '导航与响应式', en: 'Navigation & Layout', groupZh: '共享组件', groupEn: 'Components' },
  { id: 'media-reader', group: 'components', icon: 'Book', zh: '媒体与阅读原语', en: 'Media & Reader', groupZh: '共享组件', groupEn: 'Components' },
  { id: 'feedback-icons', group: 'components', icon: 'Updates', zh: '反馈、浮层与图标', en: 'Feedback & Icons', groupZh: '共享组件', groupEn: 'Components' },
];

export const SURFACE_TIERS = [
  {
    name: 'Flat Opaque',
    compose: 'Surface(surfaceContainerLow / surface, 1.dp outlineVariant)',
    zh: '0dp 阴影平铺卡片，通过中性表面层级与 1dp 边框区分层次。',
    en: '0dp flat card separated via neutral surface containers and 1dp outlineVariant.',
    cls: 'ev-card',
  },
  {
    name: 'EviloGlassSurface',
    compose: 'EviloGlassSurface.kt (92% surfaceContainer + vertical shine)',
    zh: '单层半透明玻璃表面，内部顶部柔和渐变高光，用于浮层提示与工具条。',
    en: 'Single-layer 92% translucent surface with interior top highlight for tooltips and controls.',
    cls: 'ev-surface-glass',
  },
  {
    name: 'EviloNavigationGlass',
    compose: 'EviloNavigationGlass.kt (16dp BlurEffect + isolated dropShadow)',
    zh: '16dp 背景模糊玻璃（不支持时回退高密渐变），外阴影与裁切层严格隔离。',
    en: '16dp backdrop blur (dense gradient fallback where unsupported) with clip-isolated dropShadow.',
    cls: 'ev-nav-glass',
  },
  {
    name: 'EviloSheetAppearance',
    compose: 'EviloSheetAppearance.kt (94% container / 24% scrim / 18% handle shine)',
    zh: '模态底部表单统一材质，28dp 顶圆角并绑定 400ms SheetScheme。',
    en: 'Shared modal bottom sheet material with 28dp top corners and 400ms SheetScheme.',
    cls: 'ev-panel-glass',
  },
];

export const RADIUS_SCALE = [
  { token: 'EviloRadius.ExtraSmall', css: '--ev-r-xs', px: '8dp', zh: '紧凑标签 / 行内代码', en: 'Compact tags / inline code' },
  { token: 'EviloRadius.Small', css: '--ev-r-sm', px: '12dp', zh: '头像 / 小芯片 / 关闭按钮', en: 'Avatars / chips / close' },
  { token: 'EviloRadius.Medium', css: '--ev-r-md', px: '16dp', zh: '封面 / 列表行 / 图标按钮', en: 'Covers / rows / icon buttons' },
  { token: 'EviloRadius.Large', css: '--ev-r-lg', px: '24dp', zh: '分组设置 / 卡片 / 横幅', en: 'Settings groups / cards / banners' },
  { token: 'EviloRadius.ExtraLarge', css: '--ev-r-xl', px: '28dp', zh: 'AlertDialog / ModalSheet', en: 'AlertDialog / ModalSheet' },
  { token: 'CircleShape (Pill)', css: '--ev-r-pill', px: '999px', zh: '胶囊导航 / 搜索栏 / 按钮 / 滑块', en: 'Capsule / search / buttons / sliders' },
];

export const BREAKPOINT_SPECS = {
  compact: {
    maxW: '390px',
    pad: '16px',
    cols: 1,
    zh: 'Android / iOS 手机 (< 600dp) · 边距 16dp · 1 列流 · 最小触控 48dp',
    en: 'Android / iOS Phones (< 600dp) · 16dp padding · 1 col · 48dp min touch',
  },
  medium: {
    maxW: '680px',
    pad: '16px',
    cols: 2,
    zh: '折叠屏 / 平板竖屏 (600–839dp) · 边距 16dp · 2 列 · 居中 ≤ 1200dp',
    en: 'Foldables / Tablets (600–839dp) · 16dp padding · 2 cols · centered ≤ 1200dp',
  },
  expanded: {
    maxW: '100%',
    pad: '24px',
    cols: 3,
    zh: 'Windows / Linux / macOS / Web (≥ 840dp) · 边距 24dp · ContentMaxWidth 1200dp · ReaderMaxWidth 900dp',
    en: 'Windows / Linux / macOS / Web (≥ 840dp) · 24dp padding · ContentMaxWidth 1200dp · ReaderMaxWidth 900dp',
  },
};

export const HISTORY_CHIP_PALETTES = {
  light: [
    ['#DDEAF6', '#163854'], ['#E3E0F5', '#2E265B'], ['#DDF0E7', '#154430'],
    ['#F5E5D8', '#522C13'], ['#F4E0EB', '#561E3B'], ['#E8ECD9', '#343D14'],
  ],
  dark: [
    ['#21384B', '#CFE6FA'], ['#312A52', '#E2DCFA'], ['#1D3E30', '#C9F0DD'],
    ['#482E1E', '#F8DFC9'], ['#4B2339', '#F8D8EA'], ['#353D1F', '#E4ECBF'],
  ],
};

export function historyChipRole(term) {
  let h = 2166136261;
  for (let i = 0; i < term.length; i++) {
    h ^= term.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return Math.abs(h) % 6;
}
