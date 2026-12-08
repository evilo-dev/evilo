import { isReadable } from './mock-data.js'

export const browseLocation = (kind) => ({ name: 'browse', params: { kind } })
export const catalogLocation = (kind, pluginId, search = false) => ({
  name: search ? 'catalog-search' : 'catalog', params: { kind, pluginId },
})

export const pluginManagementLocation = (view = 'installed') => ({
  name: 'plugin-management', query: view === 'installed' ? {} : { view },
})

export function sourcesLocation(page = 'sources', { kind, ...params } = {}) {
  // Only old /browse/:kind/sources links carry a kind; it is never a source filter.
  return kind ? { name: `legacy-${page}`, params: { ...params, kind } } : { name: page, params }
}

export const browsePluginLocation = (kind, pluginId) => ({ name: 'browse-plugin', params: { kind, pluginId } })

export function sourcePluginLocation({ id, source }, { kind = '', version } = {}) {
  const location = sourcesLocation('source-plugin', { kind, sourceId: source, pluginId: id })
  return version ? { ...location, query: { version } } : location
}

export function originLocation(route) {
  const { origin } = route.meta
  return origin === 'browse' || origin === 'search'
    ? catalogLocation(route.params.kind, route.params.pluginId, origin === 'search')
    : { name: origin, params: { kind: route.params.kind } }
}

export function workLocation(origin, work, reader = false, chapterId = '') {
  const params = { kind: work.kind, workId: work.id }
  if (origin === 'browse' || origin === 'search') params.pluginId = work.plugin
  if (reader) params.chapterId = chapterId
  return { name: `${origin}-${reader ? 'reader' : 'work'}`, params }
}

export function updateChapterLocation(work, chapterId) {
  return isReadable(work) ? workLocation('updates', work, true, chapterId)
    : { name: 'update-episode', params: { kind: work.kind, workId: work.id, chapterId } }
}
