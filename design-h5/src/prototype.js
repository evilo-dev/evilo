import { computed, inject, provide, reactive, ref, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { defaultKind, demoChapters, initialFavorites, initialProgress, isReadable, kindById, kinds, pluginById, readingPosition, workById } from './mock-data.js'
import { workLocation } from './locations.js'
import { createPluginPreview } from './plugin-preview.js'

const previewKey = Symbol('evilo-h5-preview')

export function providePreview(actions) {
  const route = useRoute()
  const router = useRouter()
  const browseKind = ref(kindById(route.params.kind)?.id ?? defaultKind)
  const browseQueries = reactive(Object.fromEntries(kinds.map(({ id }) => [id, ''])))
  const theme = ref('system')
  // A new record on re-favorite lets an in-flight check reject its old result.
  const favoriteRecords = shallowRef(initialFavorites.map((workId) => ({ workId })))
  const favorites = computed(() => favoriteRecords.value.map(({ workId }) => workById(workId)))
  const chapterBookmarks = shallowRef([])
  const savedChapters = computed(() => chapterBookmarks.value.map((entry) => ({ ...entry, work: workById(entry.workId) })))
  const progress = reactive({ ...initialProgress })
  const historyVisits = reactive(Object.fromEntries(
    Object.entries(initialProgress).map(([id, { updatedAt }]) => [id, updatedAt]),
  ))
  const pluginPreview = createPluginPreview()
  const workHeader = ref('hero')
  const workGroups = reactive({})
  const readerOptions = reactive({
    manga: { mode: 'paged', direction: 'rtl', fit: 'page', palette: 'system', indicator: true },
    novel: { mode: 'scroll', direction: 'ltr', size: 19, spacing: 1.9, margin: 24, palette: 'system', indicator: true },
  })

  const publishedChapters = reactive({})
  const updateStates = reactive(new Map())
  const checkingWorkUpdates = reactive(new Set())
  const workUpdateReports = reactive(new Map())
  const workUpdates = computed(() => favorites.value.flatMap((work) =>
    (updateStates.get(work.id)?.discoveries ?? []).map((entry) => ({ ...entry, work })))
    .sort((a, b) => b.discoveredAt - a.discoveredAt || a.work.id.localeCompare(b.work.id) || a.chapterId.localeCompare(b.chapterId)))
  const workUpdateIssues = computed(() => favorites.value.flatMap((work) => {
    const reason = updateStates.get(work.id)?.reason
    return reason ? [{ work, reason }] : []
  }))
  const readingHistory = computed(() => Object.entries(historyVisits)
    .map(([id, updatedAt]) => {
      const work = workById(id)
      return { work, updatedAt, position: savedPosition(work) }
    })
    .filter(({ work, position }) => isReadable(work) && position)
    .map((entry) => ({ ...entry, unavailable: pluginPreview.pluginUnavailableReason(pluginById(entry.work.plugin)) }))
    .sort((a, b) => b.updatedAt - a.updatedAt || a.work.id.localeCompare(b.work.id)))

  watch(() => route.meta.primary && route.params.kind, (kind) => {
    if (kind) browseKind.value = kind
  })

  function isFavorite(work) {
    return favoriteRecords.value.some(({ workId }) => workId === work.id)
  }

  function toggleFavorite(work) {
    if (isFavorite(work)) {
      favoriteRecords.value = favoriteRecords.value.filter(({ workId }) => workId !== work.id)
      updateStates.delete(work.id)
    } else favoriteRecords.value = [{ workId: work.id }, ...favoriteRecords.value]
    workUpdateReports.delete(work.kind)
  }

  function isChapterBookmarked(work, id) {
    return chapterBookmarks.value.some(({ workId, chapterId }) => workId === work.id && chapterId === id)
  }

  function removeChapterBookmark(work, id) {
    chapterBookmarks.value = chapterBookmarks.value.filter(({ workId, chapterId }) => workId !== work.id || chapterId !== id)
  }

  function toggleChapterBookmark(work, id) {
    if (isChapterBookmarked(work, id)) {
      removeChapterBookmark(work, id)
      return false
    }
    const chapter = isReadable(work) && chaptersFor(work).find(({ id: chapterId }) => chapterId === id)
    if (!chapter) return false
    chapterBookmarks.value = [{ workId: work.id, chapterId: id, title: chapter.title }, ...chapterBookmarks.value]
    return true
  }

  function chaptersFor(work) {
    const published = publishedChapters[work.id]
    if (!published) return work.chapters
    const chapters = [...work.chapters]
    const lastInGroup = chapters.findLastIndex(({ group }) => group === published.group)
    chapters.splice(lastInGroup === -1 ? chapters.length : lastInGroup + 1, 0, published)
    return chapters
  }

  function savedPosition(work, chapters = work ? chaptersFor(work) : []) {
    return isReadable(work) && progress[work.id] ? readingPosition(work, chapters, progress[work.id]) : null
  }

  async function checkWorkUpdates(kindId) {
    if (checkingWorkUpdates.has(kindId)) return
    const groups = new Map()
    for (const favorite of favoriteRecords.value) {
      const work = workById(favorite.workId)
      if (work.kind !== kindId) continue
      if (!groups.has(work.plugin)) groups.set(work.plugin, [])
      groups.get(work.plugin).push({ favorite, work })
    }
    if (!groups.size) return
    checkingWorkUpdates.add(kindId)
    workUpdateReports.delete(kindId)

    try {
      const results = []
      for (const [pluginId, entries] of groups) {
        if (!entries.some(({ favorite }) => favoriteRecords.value.includes(favorite))) continue
        const plugin = pluginById(pluginId)
        const version = pluginPreview.installations[pluginId]
        let unavailable = pluginPreview.pluginUnavailableReason(plugin)
        // Within this kind, simulate one installation at a time without fetching catalogs or reader content.
        if (!unavailable) {
          await new Promise((resolve) => window.setTimeout(resolve, 180))
          unavailable = pluginPreview.pluginUnavailableReason(plugin)
          if (!unavailable && version !== pluginPreview.installations[pluginId]) unavailable = '安装版本已变更，请重新检查'
        }
        for (const { favorite, work } of entries) {
          if (!favoriteRecords.value.includes(favorite)) continue
          const previous = updateStates.get(work.id)
          const requiredVersion = work.chapterCheckVersion
          const versionBlock = requiredVersion && requiredVersion !== version ? `示例章节列表需要插件 v${requiredVersion}` : ''
          const reason = unavailable || work.chapterCheckError || versionBlock
          if (reason) {
            updateStates.set(work.id, { ...previous, reason })
            continue
          }
          if (previous?.seen && demoChapters[work.id]) publishedChapters[work.id] ??= demoChapters[work.id]
          const baseline = !previous?.seen
          const seen = new Set(previous?.seen)
          const discoveries = [...(previous?.discoveries ?? [])]
          const discoveredAt = Date.now()
          let found = 0
          for (const { id, title } of chaptersFor(work)) {
            if (seen.has(id)) continue
            if (!baseline) {
              discoveries.push({ chapterId: id, title, discoveredAt })
              found++
            }
            seen.add(id)
          }
          updateStates.set(work.id, { seen, discoveries })
          results.push({ favorite, found, baseline })
        }
      }
      const accepted = results.filter(({ favorite }) => favoriteRecords.value.includes(favorite))
      workUpdateReports.set(kindId, {
        found: accepted.reduce((total, result) => total + result.found, 0),
        baselines: accepted.filter(({ baseline }) => baseline).length,
      })
    } finally {
      checkingWorkUpdates.delete(kindId)
    }
  }

  function recordReading(work, chapterId, unit) {
    const updatedAt = Date.now()
    progress[work.id] = { chapterId, unit, updatedAt }
    historyVisits[work.id] = updatedAt
  }

  function removeHistory(id) {
    delete historyVisits[id]
  }

  function clearHistory(kindId) {
    for (const id of Object.keys(historyVisits)) {
      if (workById(id)?.kind === kindId) removeHistory(id)
    }
  }

  function startReading(work, chapterId) {
    if (!isReadable(work)) return
    const unavailable = pluginPreview.pluginUnavailableReason(pluginById(work.plugin))
    if (unavailable) actions.notify(unavailable)
    else return router.push(workLocation(route.meta.origin, work, true, chapterId))
  }

  const preview = {
    ...pluginPreview, ...actions,
    browseKind, browseQueries, theme,
    favorites, isFavorite, toggleFavorite, savedPosition, readingHistory, removeHistory, clearHistory,
    savedChapters, isChapterBookmarked, removeChapterBookmark, toggleChapterBookmark,
    chaptersFor, recordReading, startReading, workHeader, workGroups, readerOptions,
    workUpdates, workUpdateIssues, workUpdateReports, checkingWorkUpdates, checkWorkUpdates,
  }
  provide(previewKey, preview)
  return preview
}

export const usePreview = () => inject(previewKey)
