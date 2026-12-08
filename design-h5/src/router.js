import { createRouter, createWebHashHistory } from 'vue-router'
import BrowsePage from './views/BrowsePage.vue'
import CatalogPage from './views/CatalogPage.vue'
import CollectionPage from './views/CollectionPage.vue'
import SettingsPage from './views/MorePage.vue'
import PluginPage from './views/PluginPage.vue'
import ReaderPage from './views/ReaderPage.vue'
import SourcesPage from './views/SourcesPage.vue'
import WorkPage from './views/WorkPage.vue'
import { browseLocation, originLocation, pluginManagementLocation, sourcePluginLocation, sourcesLocation } from './locations.js'
import { defaultKind, isReadable, kindById, pluginById, workById } from './mock-data.js'
import { destinationLocation, navigationForKind } from './navigation.js'

const route = (path, name, component, screen, origin = name, primary) => ({
  path, name, component, meta: { screen, origin, primary },
})
const legacyRoute = (path, name) => ({ path, redirect: ({ params }) => ({ name, params }) })
const catalogPath = '/browse/:kind/plugin/:pluginId'
const episodePath = '/my/updates/:kind/work/:workId/episode/:chapterId'
const collections = [
  ['/history/:kind', 'history', 'history'],
  ['/my/updates/:kind', 'updates', 'updates'],
  ['/favorites/:kind', 'favorites', 'favorites'],
  ['/favorites/:kind/chapters', 'chapters', 'favorites'],
]
const origins = [[catalogPath, 'browse'], [`${catalogPath}/search`, 'search'], ...collections]
const legacyCollections = [
  ['/my', 'favorites'],
  ['/history', 'history'],
  ['/favorites', 'favorites'],
  ['/favorites/shelf', 'favorites'],
  ['/my/updates', 'updates'],
]
const sourcePages = [
  ['', 'sources', SourcesPage],
  ['/add', 'source-add', SourcesPage],
  ['/:sourceId', 'source-catalog', SourcesPage],
  ['/:sourceId/settings', 'source-settings', SourcesPage],
  ['/:sourceId/plugin/:pluginId', 'source-plugin', PluginPage, 'plugin'],
]
const startupLocation = destinationLocation(undefined, defaultKind)

function legacyCollectionRoute(path, name) {
  return {
    path,
    redirect: ({ params }) => ({ name, params: { ...params, kind: workById(params.workId)?.kind ?? defaultKind } }),
  }
}

export const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/', redirect: startupLocation },
    route('/browse/:kind', 'browse', BrowsePage, 'browse', 'browse', 'browse'),
    route('/browse/plugins', 'plugin-management', SourcesPage, 'plugin-management'),
    ...sourcePages.flatMap(([suffix, name, component, screen = name]) => [
      route(`/browse/sources${suffix}`, name, component, screen),
      route(`/browse/:kind/sources${suffix}`, `legacy-${name}`, component, screen),
      legacyRoute(`/more/sources${suffix}`, name),
    ]),
    route(catalogPath, 'catalog', CatalogPage, 'catalog', 'browse'),
    route(`${catalogPath}/search`, 'catalog-search', CatalogPage, 'catalog-search', 'search'),
    route(`${catalogPath}/info`, 'browse-plugin', PluginPage, 'plugin'),
    ...collections.map(([path, id, primary]) => route(path, id, CollectionPage, id, id, primary)),
    route('/my/settings', 'settings', SettingsPage, 'settings'),
    route('/my/settings/about', 'about', SettingsPage, 'about'),
    legacyRoute('/more', 'settings'),
    legacyRoute('/more/settings', 'settings'),
    legacyRoute('/more/about', 'about'),
    { path: '/more/plugins', redirect: pluginManagementLocation() },
    { path: '/more/plugins/:pluginId', redirect: ({ params }) => {
      const plugin = pluginById(params.pluginId)
      return plugin ? sourcePluginLocation(plugin) : pluginManagementLocation()
    } },
    ...origins.flatMap(([base, origin]) => [
      route(`${base}/work/:workId`, `${origin}-work`, WorkPage, 'work', origin),
      route(`${base}/work/:workId/read/:chapterId?`, `${origin}-reader`, ReaderPage, 'reader', origin),
    ]),
    route(episodePath, 'update-episode', WorkPage, 'work', 'updates'),
    ...legacyCollections.flatMap(([base, origin]) => [
      legacyCollectionRoute(base, origin),
      legacyCollectionRoute(`${base}/work/:workId`, `${origin}-work`),
      legacyCollectionRoute(`${base}/work/:workId/read/:chapterId?`, `${origin}-reader`),
    ]),
    legacyCollectionRoute('/my/updates/work/:workId/episode/:chapterId', 'update-episode'),
    { path: '/:pathMatch(.*)*', redirect: startupLocation },
  ],
})

router.beforeEach((to) => {
  const { kind, sourceId, pluginId, workId } = to.params
  const { origin, screen } = to.meta
  if (kind && !kindById(kind)) return { ...startupLocation, replace: true }
  if (to.meta.primary && !navigationForKind(kind).items.some(({ id }) => id === to.meta.primary)) {
    return { ...destinationLocation(to.meta.primary, kind), replace: true }
  }
  if (origin === 'chapters' && !navigationForKind(kind).favoriteViews.length) {
    return { name: 'favorites', params: { kind }, replace: true }
  }
  if (pluginId !== undefined) {
    const plugin = pluginById(pluginId)
    if (sourceId) {
      if (!plugin || plugin.source !== sourceId) {
        return { ...sourcesLocation('source-catalog', { kind, sourceId }), replace: true }
      }
    } else if (!plugin || !plugin.kinds.includes(kind)) {
      return { ...browseLocation(kind ?? defaultKind), replace: true }
    }
  }
  if (workId === undefined) return
  const work = workById(workId)
  if (!work || work.kind !== kind || (pluginId && work.plugin !== pluginId) ||
    ((origin === 'history' || screen === 'reader') && !isReadable(work)) ||
    (to.name === 'update-episode' && isReadable(work))) {
    return { ...originLocation(to), replace: true }
  }
})
